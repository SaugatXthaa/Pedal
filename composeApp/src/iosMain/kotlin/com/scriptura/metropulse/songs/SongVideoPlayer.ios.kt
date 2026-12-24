package com.scriptura.metropulse.songs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.create
import platform.WebKit.WKAudiovisualMediaTypeNone
import platform.WebKit.WKUserContentController
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration

/* iOS in-app YouTube embed — WKWebView with inline autoplay enabled
 * (allowsInlineMediaPlayback + no user-gesture requirement), the same
 * youtube-nocookie iframe the web version embeds. */

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun SongVideoPlayer(videoId: String, modifier: Modifier) {
    val web = remember {
        val config = WKWebViewConfiguration().apply {
            allowsInlineMediaPlayback = true
            mediaTypesRequiringUserActionForPlayback = WKAudiovisualMediaTypeNone
            userContentController = WKUserContentController()
        }
        WKWebView(CGRectMake(0.0, 0.0, 300.0, 300.0), configuration = config)
    }
    var loadedId by remember { mutableStateOf("") }

    UIKitView(
        factory = { web },
        update = {
            if (loadedId != videoId) {
                loadedId = videoId
                loadEmbed(web, videoId)
            }
        },
        onRelease = {
            // the PIP box closed — stop the media so audio never lingers
            runCatching { web.stopLoading() }
            runCatching { loadEmbed(web, "") }
        },
        modifier = modifier,
    )
}

@OptIn(ExperimentalForeignApi::class)
private fun loadEmbed(web: WKWebView, videoId: String) {
    web.loadHTMLString(embedHtml(videoId), baseURL = NSURL.URLWithString("https://www.youtube-nocookie.com/"))
}
