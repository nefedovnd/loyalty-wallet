package io.github.nefedovnd.loyaltywallet

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews

class CardWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val result = goAsync()
        Thread {
            try {
                val cards = runCatching { WalletStore(context).load() }.getOrDefault(emptyList())
                updateAll(context, cards)
            } finally {
                result.finish()
            }
        }.start()
    }

    companion object {
        internal const val OPEN_CODE = "io.github.nefedovnd.loyaltywallet.OPEN_CODE"
        internal const val CARD_ID = "card_id"
        private val rows = intArrayOf(R.id.widget_card_one, R.id.widget_card_two, R.id.widget_card_three)

        internal fun requestPin(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            return manager.isRequestPinAppWidgetSupported &&
                manager.requestPinAppWidget(ComponentName(context, CardWidget::class.java), null, null)
        }

        internal fun updateAll(context: Context, cards: List<WalletCard>) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, CardWidget::class.java))
            if (ids.isEmpty()) return
            val recent = cards.filter { it.lastOpenedAt > 0L }.sortedByDescending(WalletCard::lastOpenedAt)
            val shown = (cards.filter(WalletCard::pinned) + recent + cards).distinctBy(WalletCard::id).take(rows.size)
            val view = RemoteViews(context.packageName, R.layout.card_widget)
            view.setOnClickPendingIntent(R.id.widget_title, launch(context, null))
            view.setViewVisibility(R.id.widget_empty, if (shown.isEmpty()) View.VISIBLE else View.GONE)
            view.setOnClickPendingIntent(R.id.widget_empty, launch(context, null))
            rows.forEachIndexed { index, row ->
                val card = shown.getOrNull(index)
                view.setViewVisibility(row, if (card == null) View.GONE else View.VISIBLE)
                if (card != null) {
                    view.setTextViewText(row, card.name)
                    view.setContentDescription(row, card.name)
                    view.setOnClickPendingIntent(row, launch(context, card.id))
                }
            }
            manager.updateAppWidget(ids, view)
        }

        private fun launch(context: Context, cardId: String?): PendingIntent {
            val intent = Intent(context, WalletActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                action = if (cardId == null) Intent.ACTION_MAIN else OPEN_CODE
                if (cardId != null) {
                    data = Uri.fromParts("karman-card", cardId, null)
                    putExtra(CARD_ID, cardId)
                }
            }
            return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
