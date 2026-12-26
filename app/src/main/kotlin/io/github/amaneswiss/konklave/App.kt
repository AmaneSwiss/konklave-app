package io.github.amaneswiss.konklave

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var store: Store
    lateinit var links: Links
    lateinit var updates: Updates

    /** The human looks at the app right now. */
    val visible = MutableStateFlow(false)

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        links = Links(store, scope)
        updates = Updates(this)
        Notifier(this).start()
        updates.due()
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch { links.hurry() }
            }
        })
        scope.launch {
            // Connected while somebody looks, and otherwise only if the human wants that.
            combine(visible, store.background, store.hosts) { visible, background, hosts -> (visible || background) to (background && hosts.isNotEmpty()) }
                .collect { (connect, stay) ->
                    if (connect) links.start() else links.stop()
                    if (stay) LinkService.start(this@App) else LinkService.stop(this@App)
                }
        }
    }
}
