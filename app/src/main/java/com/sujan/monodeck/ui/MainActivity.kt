package com.sujan.monodeck.ui

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.sujan.monodeck.ui.theme.MonoDeckTheme
import com.sujan.monodeck.widget.MonoDeckWidgetProvider

class MainActivity : ComponentActivity() {

    private var configureWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        configureWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        val isConfigureAction = intent?.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE &&
            configureWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID

        if (isConfigureAction) {
            setResult(
                RESULT_OK,
                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, configureWidgetId)
            )
        }

        setContent {
            MonoDeckTheme {
                MonoDeckSettingsScreen(
                    initialWidgetId = configureWidgetId,
                    isWidgetConfigureFlow = isConfigureAction,
                    onFinishConfigure = {
                        MonoDeckWidgetProvider.updateAllWidgets(this)
                        finish()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        MonoDeckWidgetProvider.updateAllWidgets(this)
    }
}
