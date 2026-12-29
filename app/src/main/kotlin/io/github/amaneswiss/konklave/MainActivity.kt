package io.github.amaneswiss.konklave

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import io.github.amaneswiss.konklave.ui.Goal
import io.github.amaneswiss.konklave.ui.KonklaveTheme
import io.github.amaneswiss.konklave.ui.Screens

class MainActivity : ComponentActivity() {
    private val app get() = application as App

    /** Where a notification or a link leads. The screens take it from here once. */
    private val goal = mutableStateOf<Goal?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) goal.value = goalOf(intent)
        setContent { KonklaveTheme { Screens(app, goal) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        goalOf(intent)?.let { goal.value = it }
    }

    override fun onStart() {
        super.onStart()
        app.visible.value = true
        app.links.hurry()
        app.updates.due()
    }

    override fun onStop() {
        app.visible.value = false
        super.onStop()
    }

    private fun goalOf(intent: Intent): Goal? {
        // Opened again from the list of recent apps, an old link does not count any more.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        intent.data?.takeIf { it.scheme == "konklave" }?.let { link -> return Goal.Pair(Invitation.parse(link)) }
        val host = intent.getStringExtra("host") ?: return null
        val room = intent.getStringExtra("room") ?: return null
        return Goal.Show(host, room, intent.getStringExtra("agent"), intent.getBooleanExtra("open", false))
    }
}
