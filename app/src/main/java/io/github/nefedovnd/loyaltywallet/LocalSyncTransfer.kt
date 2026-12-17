package io.github.nefedovnd.loyaltywallet

import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import javax.net.ssl.SSLSocket

internal class LocalSyncTransfer(socket: SSLSocket, private val store: WalletStore) {
    val input = DataInputStream(socket.inputStream.buffered())
    val output = DataOutputStream(socket.outputStream.buffered())

    fun send(state: CardSyncState) {
        val manifest = state.json().toString().toByteArray(Charsets.UTF_8)
        require(manifest.size <= 32 * MIB) { "Список карт слишком большой для синхронизации." }
        output.writeInt(manifest.size)
        output.write(manifest)
        output.flush()

        val photos = state.photos
        val count = input.readInt()
        require(count in 0..minOf(photos.size, 10_000))
        val needed = List(count) { input.readUTF() }
        require(needed.distinct().size == count && needed.all { it in photos })
        for (name in needed) {
            val bytes = store.photoBytes(name)
            output.writeInt(bytes.size)
            output.write(bytes)
        }
        output.flush()
    }

    fun receive(): CardSyncState {
        val size = input.readInt()
        require(size in 1..32 * MIB) { "Телефон отправил слишком большой список карт." }
        val manifest = ByteArray(size).also(input::readFully)
        val state = CardSyncState.read(JSONObject(manifest.toString(Charsets.UTF_8)))
        val needed = state.photos.filterNot(store::hasPhoto)
        require(needed.size <= 10_000)
        output.writeInt(needed.size)
        needed.forEach(output::writeUTF)
        output.flush()

        var received = 0L
        for (name in needed) {
            val photoSize = input.readInt()
            require(photoSize in 1..12 * MIB) { "Телефон отправил слишком большое изображение." }
            received += photoSize
            require(received <= 512L * MIB) { "Получено 512 МБ фотографий. Запустите синхронизацию ещё раз, чтобы продолжить." }
            store.restoreImage(name, ByteArray(photoSize).also(input::readFully))
        }
        return state
    }
}
