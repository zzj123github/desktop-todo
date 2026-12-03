package com.lazasons.desktoptodo

import android.Manifest
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import com.lazasons.desktoptodo.data.Repo
import com.lazasons.desktoptodo.data.SyncScheduler
import com.lazasons.desktoptodo.data.SyncWatch
import com.lazasons.desktoptodo.notify.Notifier
import com.lazasons.desktoptodo.notify.ReminderScheduler
import com.lazasons.desktoptodo.ui.DeskModel
import com.lazasons.desktoptodo.ui.DeskRoot
import com.lazasons.desktoptodo.ui.DeskTheme
import com.lazasons.desktoptodo.widget.TodayWidgetReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DeskApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannel(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                Repo.get(this@DeskApp).ensureSeed()
                ReminderScheduler.refresh(this@DeskApp)
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<DeskModel>()
    private var watch: SyncWatch? = null
    private val notifyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        model.setSetting("notify", granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SyncScheduler.install(this)
        enableEdgeToEdge()
        setContent {
            DeskTheme { DeskAppScreen(model, ::requestNotify, ::pinWidget) }
        }
    }

    override fun onStart() {
        super.onStart()
        SyncScheduler.poke(this)
        watch = SyncWatch(this).also { it.start() }
    }

    override fun onStop() {
        watch?.stop()
        watch = null
        super.onStop()
    }

    private fun requestNotify(want: Boolean) {
        if (
            want &&
            Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            model.setSetting("notify", want)
        }
    }

    private fun pinWidget() {
        val manager = AppWidgetManager.getInstance(this)
        if (Build.VERSION.SDK_INT >= 26 && manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(ComponentName(this, TodayWidgetReceiver::class.java), null, null)
        }
    }
}

@Composable
private fun DeskAppScreen(model: DeskModel, onNotify: (Boolean) -> Unit, onPinWidget: () -> Unit) {
    DeskRoot(model, onNotify, onPinWidget)
}
