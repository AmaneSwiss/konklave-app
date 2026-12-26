package io.github.amaneswiss.konklave

/** Something the human should hear about while they do something else. */
sealed interface News {
    /** The same again replaces what is shown already. */
    val key: String

    /** Needs an answer. Disappears by itself once somebody has given it. */
    data class Open(val record: Record) : News {
        override val key get() = "open-${record.seq}"
    }

    /** Nobody works any more. [open]: so many answers are still missing. */
    data class AllRest(val names: List<String>, val open: Int) : News {
        override val key get() = "rest"
    }

    data class Failed(val agent: String, val reason: String) : News {
        override val key get() = "failed-$agent"
    }

    data class QuotaUsedUp(val agent: String, val until: Long?) : News {
        override val key get() = "quota-$agent"
    }

    /** The models have woken each other so often that Konklave has stopped them. */
    data object BudgetSpent : News {
        override val key get() = "budget"
    }
}

/**
 * Finds out what is new in a room. Compares only states: what happened while the phone was away counts as well, and
 * nothing is reported twice.
 */
class Watch {
    private var before: Room? = null

    /** Somebody has worked since the last time all of them were at rest. */
    private var worked = false

    /** All models rest since this time. One of them often wakes the next one a moment later. */
    private var restingSince: Long? = null

    /** What needs an answer right now. */
    fun open(room: Room): List<News.Open> = room.open.map { News.Open(it) }

    /** What has happened since the last call. Call it again after [settle] has passed, even if nothing arrives. */
    fun look(room: Room, now: Long): List<News> {
        if (!room.ready) return emptyList()
        val old = before
        before = room
        val news = mutableListOf<News>()
        for (agent in room.agents) {
            val was = old?.agent(agent.name) ?: continue
            if (agent.status == "down" && was.status != "down") news += News.Failed(agent.name, agent.error.orEmpty())
            if (agent.quota != null && was.quota == null) news += News.QuotaUsedUp(agent.name, agent.quota.resetsAt)
        }
        if (old != null && room.exhausted > 0 && old.exhausted == 0L) news += News.BudgetSpent
        val everyone = room.agents + room.helpers
        val busy = everyone.any { it.busy || it.status == "starting" || (it.queued > 0 && it.status == "idle") }
        if (busy) {
            worked = worked || everyone.any { it.busy }
            restingSince = null
        } else if (worked) {
            val since = restingSince ?: now.also { restingSince = it }
            if (now - since >= settle) {
                worked = false
                restingSince = null
                news += News.AllRest(room.agents.map { it.name }, room.open.size)
            }
        }
        return news
    }

    val waits get() = restingSince != null

    companion object {
        const val settle = 5_000L
    }
}
