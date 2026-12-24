package com.scriptura.metropulse.songs

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/* In-app YouTube playback for song videos — the same youtube-nocookie
 * player the web app uses (SongInlineMedia), loaded inside the app on both
 * platforms (Android → WebView, iOS → WKWebView).
 *
 * AUTOPLAY (no play-button press): the embed uses the official YouTube
 * IFrame API and calls playVideo() the moment the player is ready. Both
 * webviews are configured for gesture-free media (see platform actuals).
 * Sequence: try unmuted autoplay → if the webview's policy blocked it,
 * restart muted after 1.5 s (muted autoplay is always allowed) → unmute
 * automatically on the first PLAYING event. The video therefore starts
 * playing as soon as the floating box appears, with sound when the
 * platform allows it. */

@Composable
expect fun SongVideoPlayer(videoId: String, modifier: Modifier)

/** The embed page both platforms load — YouTube IFrame API player with
 *  guaranteed autoplay (rel=0, playsinline, same params as the website). */
internal fun embedHtml(videoId: String): String = """<!DOCTYPE html><html><head>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<style>html,body{margin:0;padding:0;background:#000;height:100%;overflow:hidden}
.wrap{position:fixed;inset:0}
#player{position:absolute;inset:0;width:100%;height:100%}
iframe{position:absolute;inset:0;width:100%;height:100%;border:0}</style>
</head><body><div class="wrap"><div id="player"></div></div>
<script>
(function(){
  var videoId="$videoId", player=null, pending=false, unmuted=false;
  function createPlayer(){
    if(player||pending||!window.YT||!YT.Player) return;
    pending=true;
    new YT.Player("player",{videoId:videoId,
      playerVars:{autoplay:1,rel:0,playsinline:1},
      events:{
        onReady:function(e){
          player=e.target;
          try{e.target.playVideo();}catch(err){}
          setTimeout(function(){
            try{
              if(e.target.getPlayerState()!==1){e.target.mute();e.target.playVideo();}
            }catch(err){}
          },1500);
        },
        onStateChange:function(e){
          if(e.data===1&&!unmuted){unmuted=true;
            try{e.target.unMute();e.target.setVolume(100);}catch(err){}
          }
        }
      }});
  }
  window.onYouTubeIframeAPIReady=function(){createPlayer();};
  var s=document.createElement("script");s.src="https://www.youtube.com/iframe_api";s.async=true;
  s.onload=createPlayer;
  document.head.appendChild(s);
  setTimeout(createPlayer,800);
  setTimeout(createPlayer,3000);
})();
</script></body></html>"""
