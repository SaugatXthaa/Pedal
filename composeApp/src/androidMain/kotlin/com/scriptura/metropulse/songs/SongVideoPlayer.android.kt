package com.scriptura.metropulse.songs

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/* Android in-app YouTube embed. Media plays inline (no external app):
 * javascript enabled, autoplay allowed WITHOUT a user gesture (so the
 * floating box autoplays), DOM storage for the YT player. Base URL is the
 * youtube-nocookie origin so the iframe is same-site. When the player
 * leaves composition (box closed) the WebView is paused + destroyed so
 * audio never keeps playing in the background. */

@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun SongVideoPlayer(videoId: String, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.loadsImagesAutomatically = true
                webViewClient = WebViewClient()
                webChromeClient = WebChromeClient()
                loadDataWithBaseURL(
                    "https://www.youtube-nocookie.com/",
                    embedHtml(videoId),
                    "text/html",
                    "utf-8",
                    null,
                )
            }
        },
        update = { web ->
            val current = web.tag as? String
            if (current != videoId) {
                web.tag = videoId
                web.loadDataWithBaseURL(
                    "https://www.youtube-nocookie.com/",
                    embedHtml(videoId),
                    "text/html",
                    "utf-8",
                    null,
                )
            }
        },
        onRelease = { web ->
            // the PIP box closed — stop the media and free the view
            try { web.onPause() } catch (_: Exception) {}
            try { web.destroy() } catch (_: Exception) {}
        },
    )
}
