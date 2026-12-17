package io.github.nefedovnd.loyaltywallet

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.SystemClock
import java.io.Closeable
import java.io.IOException
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.concurrent.LinkedBlockingQueue
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

internal data class SyncPeer(val host: Boolean, val invitation: SyncInvitation)

internal class SyncSession : Closeable {
    @Volatile var closed = false
        private set
    private val sockets = mutableSetOf<Closeable>()

    @Synchronized fun <T : Closeable> track(socket: T): T {
        if (closed) {
            socket.close()
            throw IOException("Синхронизация остановлена.")
        }
        sockets.add(socket)
        return socket
    }

    @Synchronized fun release(socket: Closeable) {
        sockets.remove(socket)
        runCatching { socket.close() }
    }

    @Synchronized override fun close() {
        closed = true
        sockets.forEach { runCatching { it.close() } }
        sockets.clear()
    }
}

internal class LocalSync(private val context: Context, private val store: WalletStore) {
    private val settings = context.getSharedPreferences("wallet-sync", Context.MODE_PRIVATE)
    private val discovery = context.getSystemService(NsdManager::class.java)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val wifi = context.getSystemService(WifiManager::class.java)
    private val identity by lazy { SyncIdentity() }

    fun peer(): SyncPeer? = settings.getString("peer", null)?.let {
        SyncPeer(settings.getBoolean("host", false), SyncInvitation.read(it))
    }

    val lastSync get() = settings.getLong("last_sync", 0L)

    fun invite(): SyncInvitation = SyncInvitation.fresh(identity.pin, addresses())

    fun remember(peer: SyncPeer) {
        check(settings.edit().putString("peer", peer.invitation.qrText()).putBoolean("host", peer.host).commit())
    }

    fun complete() { settings.edit().putLong("last_sync", System.currentTimeMillis()).apply() }

    fun forget() {
        check(settings.edit().remove("peer").remove("host").remove("last_address").remove("last_sync").commit())
    }

    fun addresses(): List<String> = NetworkInterface.getNetworkInterfaces().toList().asSequence()
        .filter { it.isUp && !it.isLoopback && !it.name.startsWith("rmnet") && !it.name.startsWith("tun") }
        .flatMap { it.inetAddresses.toList().asSequence() }.mapNotNull { it.hostAddress }
        .filter(::isLocalSyncAddress).distinct().take(12).toList()

    fun host(
        session: SyncSession, invitation: SyncInvitation, pairing: Boolean, state: CardSyncState,
        ready: () -> Unit, save: (CardSyncState) -> Unit,
    ) {
        require(identity.pin == invitation.pin) { "Нужно заново привязать телефон." }
        val server = session.track(identity.server().serverSocketFactory.createServerSocket() as SSLServerSocket)
        server.reuseAddress = true
        server.enabledProtocols = server.supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
        server.bind(InetSocketAddress("0.0.0.0", PORT))
        server.soTimeout = 800
        val registration = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) = Unit
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
        }
        val announced = runCatching {
            discovery.registerService(NsdServiceInfo().apply {
                serviceName = invitation.service
                serviceType = TYPE
                port = PORT
            }, NsdManager.PROTOCOL_DNS_SD, registration)
        }.isSuccess
        val multicast = multicastLock()
        try {
            ready()
            val stopAt = SystemClock.elapsedRealtime() + 120_000L
            while (!session.closed && SystemClock.elapsedRealtime() < stopAt) {
                val socket = try { server.accept() as SSLSocket } catch (_: SocketTimeoutException) { continue }
                session.track(socket)
                try {
                    if (!isLocalSyncAddress(socket.inetAddress.hostAddress.orEmpty())) continue
                    socket.soTimeout = 3_000
                    val wire = runCatching {
                        socket.startHandshake()
                        LocalSyncTransfer(socket, store).also { wire ->
                            require(wire.input.readInt() == MAGIC && wire.input.readBoolean() == pairing &&
                                syncSecretMatches(invitation.secret, wire.input.readUTF()))
                        }
                    }.getOrNull() ?: continue
                    socket.soTimeout = 30_000
                    if (pairing) {
                        val secret = newSyncSecret()
                        remember(SyncPeer(host = true, invitation.copy(secret = secret)))
                        wire.output.writeBoolean(true)
                        wire.output.writeUTF(secret)
                        wire.output.flush()
                    } else {
                        wire.output.writeBoolean(true)
                        wire.output.flush()
                        val incoming = wire.receive()
                        wire.send(state)
                        save(state.merge(incoming))
                        wire.output.writeBoolean(true)
                        wire.output.flush()
                        check(wire.input.readBoolean())
                    }
                    return
                } finally {
                    session.release(socket)
                }
            }
            error("Телефон не подключился. Откройте синхронизацию на обоих устройствах и повторите попытку.")
        } finally {
            if (announced) runCatching { discovery.unregisterService(registration) }
            multicast?.release()
            session.release(server)
        }
    }

    fun connect(
        session: SyncSession, invitation: SyncInvitation, pairing: Boolean, state: CardSyncState,
        save: (CardSyncState) -> Unit,
    ) {
        val candidateAddresses = LinkedBlockingQueue<String>()
        val listener = find(invitation.service, candidateAddresses)
        val multicast = multicastLock()
        val discovering = runCatching { discovery.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.isSuccess
        try {
            val socket = connectToHost(session, invitation, candidateAddresses)
            try {
                socket.soTimeout = 30_000
                val wire = LocalSyncTransfer(socket, store)
                wire.output.writeInt(MAGIC)
                wire.output.writeBoolean(pairing)
                wire.output.writeUTF(invitation.secret)
                wire.output.flush()
                check(wire.input.readBoolean())
                if (pairing) {
                    val paired = SyncInvitation.read(invitation.copy(secret = wire.input.readUTF()).qrText())
                    remember(SyncPeer(host = false, paired))
                } else {
                    wire.send(state)
                    val incoming = wire.receive()
                    check(wire.input.readBoolean())
                    save(state.merge(incoming))
                    wire.output.writeBoolean(true)
                    wire.output.flush()
                }
                settings.edit().putString("last_address", socket.inetAddress.hostAddress).apply()
            } finally {
                session.release(socket)
            }
        } finally {
            if (discovering) runCatching { discovery.stopServiceDiscovery(listener) }
            multicast?.release()
        }
    }

    private fun connectToHost(
        session: SyncSession, invitation: SyncInvitation, discovered: LinkedBlockingQueue<String>,
    ): SSLSocket {
        val factory = syncClient(invitation.pin).socketFactory
        val networks = wifiNetworks()
        val gateways = networks.flatMap { network -> connectivity.getLinkProperties(network)?.routes.orEmpty() }
            .filter { it.isDefaultRoute }.mapNotNull { it.gateway?.hostAddress }
        val hints = (invitation.addresses + listOfNotNull(settings.getString("last_address", null)) + gateways)
            .filter(::isLocalSyncAddress).distinct()
        val deadline = SystemClock.elapsedRealtime() + 20_000L
        val found = linkedSetOf<String>()
        while (!session.closed && SystemClock.elapsedRealtime() < deadline) {
            discovered.drainTo(found)
            val candidates = (found + hints).filter(::isLocalSyncAddress)
            for (host in candidates) {
                if (session.closed || SystemClock.elapsedRealtime() >= deadline) break
                val socket = session.track(factory.createSocket() as SSLSocket)
                try {
                    val address = InetSocketAddress(host, PORT)
                    networks.firstOrNull { network ->
                        connectivity.getLinkProperties(network)?.routes?.any {
                            !it.isDefaultRoute && it.matches(address.address)
                        } == true
                    }?.bindSocket(socket)
                    socket.enabledProtocols = socket.supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
                    socket.connect(address, 650)
                    socket.soTimeout = 2_500
                    socket.startHandshake()
                    return socket
                } catch (_: IOException) {
                    session.release(socket)
                }
            }
            Thread.sleep(250)
        }
        error("Телефон не найден. Подключите оба устройства к одной сети и запустите синхронизацию на первом телефоне.")
    }

    @Suppress("DEPRECATION")
    private fun wifiNetworks(): List<Network> = connectivity.allNetworks.filter { network ->
        val capabilities = connectivity.getNetworkCapabilities(network)
        capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
    }

    private fun multicastLock() = runCatching { wifi.createMulticastLock("KarmanSync").apply { acquire() } }.getOrNull()

    @Suppress("DEPRECATION")
    private fun find(name: String, addresses: LinkedBlockingQueue<String>) = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(type: String) = Unit
        override fun onDiscoveryStopped(type: String) = Unit
        override fun onStartDiscoveryFailed(type: String, code: Int) = Unit
        override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
        override fun onServiceLost(info: NsdServiceInfo) = Unit
        override fun onServiceFound(info: NsdServiceInfo) {
            if (info.serviceName != name) return
            runCatching { discovery.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, code: Int) = Unit
                override fun onServiceResolved(info: NsdServiceInfo) {
                    if (info.port == PORT) info.host?.hostAddress?.let(addresses::offer)
                }
            }) }
        }
    }

    private companion object {
        const val TYPE = "_karman-sync._tcp."
        const val PORT = 47659
        const val MAGIC = 0x4B415231
    }
}
