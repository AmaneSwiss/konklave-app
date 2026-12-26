package io.github.amaneswiss.konklave

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Turns what happens in the rooms into notifications, and takes them back once they are settled. */
class Notifier(private val app: App) {
    private val rooms = HashMap<RoomLink, Job>()

    fun start() {
        channels()
        app.scope.launch {
            app.links.hosts.collectLatest { hosts ->
                combine(hosts.map { it.rooms }.ifEmpty { listOf(MutableStateFlow(emptyList<RoomLink>())) }) { all -> all.flatMap { it } }.collect { now ->
                    (rooms.keys - now.toSet()).forEach { gone ->
                        rooms.remove(gone)?.cancel()
                        cancelAll(gone)
                    }
                    now.filter { it !in rooms }.forEach { link -> rooms[link] = app.scope.launch { follow(link) } }
                }
            }
        }
    }

    private suspend fun follow(link: RoomLink) {
        val watch = Watch()
        val shown = HashSet<String>()
        // What was already open before is no surprise, for example after the human has closed the app.
        var quiet = false
        combine(link.room, app.visible) { room, visible -> room to visible }.collectLatest { (room, visible) ->
            if (!room.ready) return@collectLatest
            val open = watch.open(room).associateBy { it.key }
            (shown - open.keys).forEach { cancel(link, it) }
            shown.retainAll(open.keys)
            if (visible) {
                shown.forEach { cancel(link, it) }
                shown.clear()
                quiet = true
            } else {
                open.values.filter { it.key !in shown }.forEach {
                    post(link, it, quiet)
                    shown += it.key
                }
                quiet = false
            }
            while (true) {
                val news = watch.look(link.room.value, SystemClock.elapsedRealtime())
                if (!visible) news.forEach { post(link, it, false) }
                if (!watch.waits) break
                delay(1_000)
            }
        }
    }

    private fun tag(link: RoomLink, key: String) = "${link.host.host.id}/${link.info.id}/$key"

    private fun cancel(link: RoomLink, key: String) = NotificationManagerCompat.from(app).cancel(tag(link, key), NEWS)

    private fun cancelAll(link: RoomLink) {
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.activeNotifications.filter { it.tag?.startsWith(tag(link, "")) == true }.forEach { manager.cancel(it.tag, it.id) }
    }

    private fun post(link: RoomLink, news: News, silent: Boolean) {
        val (channel, title, text) = when (news) {
            is News.Open -> {
                val entry = news.record.entry
                when (entry.kind) {
                    "approval" -> Triple(APPROVALS, app.getString(R.string.approval_ask, app.action(entry.title), news.record.agent), entry.detail)
                    "changes" -> Triple(DECISIONS, app.getString(R.string.changes_title, entry.request.toString()), entry.files.joinToString("\n") { it.path })
                    else -> Triple(DECISIONS, app.getString(R.string.decision_asks, entry.by), plain(entry.question))
                }
            }
            is News.AllRest -> Triple(REST, app.getString(R.string.news_rest),
                if (news.open == 0) news.names.joinToString() else app.resources.getQuantityString(R.plurals.news_open, news.open, news.open))
            is News.Failed -> Triple(TROUBLE, app.getString(R.string.news_failed, news.agent), news.reason)
            is News.QuotaUsedUp -> Triple(TROUBLE, app.getString(R.string.news_quota, news.agent),
                news.until?.let { app.getString(R.string.quota_back_at, app.moment(it)) } ?: app.getString(R.string.quota_reset_unknown))
            News.BudgetSpent -> Triple(TROUBLE, app.getString(R.string.news_budget), app.getString(R.string.news_budget_hint))
        }
        val agent = when (news) {
            is News.Open -> news.record.agent
            is News.Failed -> news.agent
            is News.QuotaUsedUp -> news.agent
            else -> null
        }
        val builder = NotificationCompat.Builder(app, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSubText(link.info.name)
            .setWhen(if (news is News.Open && news.record.at > 0) news.record.at else System.currentTimeMillis())
            .setGroup(tag(link, ""))
            .setAutoCancel(true)
            .setSilent(silent)
            // The question may be about anything. On a locked screen only its kind is visible.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(app, channel).setSmallIcon(R.drawable.ic_notification).setContentTitle(app.getString(names.getValue(channel))).build())
            .setContentIntent(opens(app, link, agent, news is News.Open))
        if (news is News.Open) actions(link, news.record).forEach(builder::addAction)
        show(app, NEWS, builder.build(), tag(link, news.key))
    }

    /** Answers without opening the app. Android only offers them once the phone is unlocked, and older ones cannot do that. */
    private fun actions(link: RoomLink, record: Record): List<NotificationCompat.Action> {
        if (Build.VERSION.SDK_INT < 31) return emptyList()
        val entry = record.entry
        val id = entry.id?.contentOrNull ?: return emptyList()
        val action = { label: String, code: Int, answer: String, input: RemoteInput? ->
            val intent = Intent(app, Reply::class.java).setData("konklave-reply:${tag(link, record.seq.toString())}/$code".toUri())
                .putExtra("host", link.host.host.id).putExtra("room", link.info.id).putExtra("agent", record.agent)
                .putExtra("kind", entry.kind).putExtra("id", id).putExtra("answer", answer).putExtra("tag", tag(link, "open-${record.seq}"))
            val mutable = if (input != null) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
            val pending = PendingIntent.getBroadcast(app, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
            NotificationCompat.Action.Builder(0, label, pending).setAuthenticationRequired(true).setAllowGeneratedReplies(false)
                .apply { if (input != null) addRemoteInput(input) }.build()
        }
        return when (entry.kind) {
            "approval" -> listOf(action(app.getString(R.string.approval_allow), 1, "true", null), action(app.getString(R.string.approval_deny), 0, "false", null))
            "decision" -> entry.options.take(2).mapIndexed { i, option -> action(option.label, i, i.toString(), null) } +
                action(app.getString(R.string.decision_other), 9, "", RemoteInput.Builder(Reply.TEXT).setLabel(app.getString(R.string.decision_comment)).build())
            else -> emptyList()
        }
    }

    private fun channels() {
        val manager = app.getSystemService(NotificationManager::class.java)
        val levels = mapOf(DECISIONS to NotificationManager.IMPORTANCE_HIGH, APPROVALS to NotificationManager.IMPORTANCE_HIGH, STANDING to NotificationManager.IMPORTANCE_MIN,
            UPDATES to NotificationManager.IMPORTANCE_LOW)
        names.forEach { (id, name) ->
            manager.createNotificationChannel(NotificationChannel(id, app.getString(name), levels[id] ?: NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    companion object {
        const val CONNECTION = 1
        private const val NEWS = 2
        private const val UPDATE = 3
        const val DECISIONS = "decisions"
        const val APPROVALS = "approvals"
        const val REST = "rest"
        const val TROUBLE = "trouble"
        private const val STANDING = "connection"
        private const val UPDATES = "updates"
        val names = linkedMapOf(DECISIONS to R.string.channel_decisions, APPROVALS to R.string.channel_approvals, REST to R.string.channel_rest,
            TROUBLE to R.string.channel_trouble, UPDATES to R.string.channel_updates, STANDING to R.string.channel_connection)

        fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        fun show(context: Context, id: Int, notification: Notification, tag: String? = null) {
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            NotificationManagerCompat.from(context).notify(tag, id, notification)
        }

        fun update(context: Context, version: String) = show(context, UPDATE, NotificationCompat.Builder(context, UPDATES).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.update_found, version)).setContentText(context.getString(R.string.update_open)).setAutoCancel(true)
            .setContentIntent(opens(context, null, null, false)).build())

        /** Opens the dialog of a model, or what is open in the room. */
        fun opens(context: Context, link: RoomLink?, agent: String?, open: Boolean): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (link != null) {
                intent.data = "konklave-open:${link.host.host.id}/${link.info.id}/${agent.orEmpty()}/$open".toUri()
                intent.putExtra("host", link.host.host.id).putExtra("room", link.info.id).putExtra("agent", agent).putExtra("open", open)
            }
            return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        fun connection(context: Context, hosts: List<Triple<String, Reach, Int>>): Notification {
            val text = hosts.joinToString("\n") { (name, reach, rooms) ->
                val state = if (reach == Reach.Connected) context.resources.getQuantityString(R.plurals.rooms, rooms, rooms) else context.getString(reach.label)
                "$name: $state"
            }
            return NotificationCompat.Builder(context, STANDING).setSmallIcon(R.drawable.ic_notification).setOngoing(true).setSilent(true)
                .setContentTitle(context.getString(R.string.app_name)).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(opens(context, null, null, false)).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED).build()
        }
    }
}

val Reach.label
    get() = when (this) {
        Reach.Connecting -> R.string.reach_connecting
        Reach.Connected -> R.string.reach_connected
        Reach.Unreachable -> R.string.reach_unreachable
        Reach.NotPaired -> R.string.reach_not_paired
    }

/** An answer given in a notification. */
class Reply : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as App
        val link = app.links.find(intent.getStringExtra("host"), intent.getStringExtra("room"))
        val id = intent.getStringExtra("id") ?: return
        val answer = intent.getStringExtra("answer").orEmpty()
        val typed = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(TEXT)?.toString()?.trim()
        val pending = goAsync()
        app.scope.launch {
            val problem = when {
                link == null -> RoomLink.LOST
                intent.getStringExtra("kind") == "approval" ->
                    link.send("answer_approval", "agent" to intent.getStringExtra("agent"), "id" to id, "allow" to (answer == "true"))
                else -> link.send("decide", "id" to id.toLongOrNull(), "option" to answer.toIntOrNull(), "comment" to typed.orEmpty())
            }
            // If it went through, the notification disappears with the open question. Otherwise it says why not.
            if (problem != null) {
                val text = app.reason(problem)
                Notifier.show(app, 2, NotificationCompat.Builder(app, Notifier.TROUBLE).setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(app.getString(R.string.news_not_sent)).setContentText(text).setAutoCancel(true)
                    .setContentIntent(Notifier.opens(app, link, intent.getStringExtra("agent"), true)).build(), intent.getStringExtra("tag"))
            }
            pending.finish()
        }
    }

    companion object {
        const val TEXT = "text"
    }
}
