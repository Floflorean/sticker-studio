package com.stickerstudio

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect

class MainActivity : ComponentActivity() {
    private val model by viewModels<StudioModel>()
    private val enablePack =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_CANCELED) {
                model.message =
                    result.data?.getStringExtra("validation_error")
                        ?: "WhatsApp did not confirm adding the pack. You can try again."
            } else model.message = "WhatsApp finished the add-pack request."
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        requestHighestRefreshRate()
        setContent {
            val isDark = model.isDarkAmoled
            LaunchedEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle =
                        if (isDark) SystemBarStyle.dark(Color.TRANSPARENT)
                        else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    navigationBarStyle =
                        if (isDark) SystemBarStyle.dark(Color.TRANSPARENT)
                        else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                )
            }
            StudioTheme(darkAmoled = isDark) {
                RadialThemeRevealHost(
                    isDark = isDark,
                    onFlipTheme = { model.isDarkAmoled = it },
                ) { triggerReveal ->
                    StudioApp(
                        model = model,
                        onToggleTheme = triggerReveal,
                        export = { pack, target ->
                            try {
                                enablePack.launch(
                                    Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK")
                                        .setPackage(target)
                                        .putExtra("sticker_pack_id", pack.id)
                                        .putExtra("sticker_pack_authority", "$packageName.stickers")
                                        .putExtra("sticker_pack_name", pack.name)
                                )
                            } catch (e: Exception) {
                                model.message = "Could not open WhatsApp: ${e.message}"
                            }
                        },
                    )
                }
            }
        }
        if (savedInstanceState == null) receive(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
    }

    private fun requestHighestRefreshRate() {
        runCatching {
            val activeDisplay =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    display
                } else {
                    @Suppress("DEPRECATION") windowManager.defaultDisplay
                }
            val currentMode = activeDisplay?.mode ?: return
            val bestMode =
                activeDisplay.supportedModes
                    .filter {
                        it.physicalWidth == currentMode.physicalWidth &&
                            it.physicalHeight == currentMode.physicalHeight
                    }
                    .maxByOrNull { it.refreshRate }
            if (bestMode != null && bestMode.refreshRate > 60f) {
                val attrs = window.attributes
                attrs.preferredDisplayModeId = bestMode.modeId
                window.attributes = attrs
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun receive(intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_VIEW) {
            val uri = intent.data
            if (uri != null && (uri.scheme == "content" || uri.scheme == "file")) {
                model.receive(listOf(uri))
            }
            intent.action = null
            return
        }
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return
        val uris =
            buildList {
                    if (action == Intent.ACTION_SEND_MULTIPLE)
                        addAll(
                            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                        )
                    else intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { add(it) }
                    intent.clipData?.let { clip ->
                        for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { add(it) }
                    }
                }
                .distinct()
                .filter { it.scheme == "content" || it.scheme == "file" }
        if (uris.isEmpty())
            model.message =
                "No readable media was shared. Share actual image, MP4 or .wastickers files; pack links and codes are not supported."
        else model.receive(uris)
        intent.action = null
    }
}
