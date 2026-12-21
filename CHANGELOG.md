# Changelog

## 0.7 - 2026-12-21

- **Every quality plays straight from YouTube again, without an Invidious instance** (issues
  #13, #36, #41, #44). YouTube's creator app for iPhone (the IOS_PRODUCER client) still gets
  H.264 streams up to 1080p whose links play to the end with no token; the proxy muxes 360p,
  720p and 1080p out of them. "Select in app" no longer needs an instance. The single 360p file
  is used where YouTube still hands it out. Invidious instances are only a fallback now, for a
  video YouTube gives nothing for or whose links it refuses.
- **New "gecko" build** for Android 4.1 and later (much bigger: GeckoView 118). It can mint
  YouTube's proof-of-origin tokens on phones older than Android 6 (switch "Mint a
  proof-of-origin token" on; off by default, since tokens unlock nothing more today). GeckoView
  runs in a process of its own only while it mints, a few seconds once in six hours, and ends a
  minute later, so the proxy keeps its usual memory the rest of the time. When it happens to run,
  it also signs the web client's 360p links (yt-dlp's EJS solver). The classic build is
  unchanged in size, runs from Android 2.3 and plays every quality without it.
- **Android 9 and later can use the instance list.** The app blocked plain-http traffic, so the
  list (and every http instance on it) failed there; only a manually entered https instance
  worked.
- **Instance links that pointed nowhere are fixed.** Some instances name an internal port, a LAN
  address or another domain of theirs in their video links; those are now pointed at the address
  the instance was reached at. On Android before 7.1, which does not trust Let's Encrypt's newer
  certificates, an http-listed instance's https links are opened over http.
- Signed-in requests of the mobile web client were refused ("Origin doesn't match Host").
- **The proxy names itself to the instances** ("YoutubeLocalProxy/0.7" with a link to this page)
  instead of pretending to be Firefox (issue #29). Instances are still tried in a random order.
- **Play Music:** a song whose instance fails to deliver the audio is tried once more with another
  instance.
- **YouTube 12.x Home goes on when scrolled**: the account's own feed page after page when signed
  in, the chart up to about 100 videos when not (issue #25).
- **Live streams** are answered with YouTube's HLS playlist on 12.x, which plays them in the app's
  own HLS player when YouTube hands the playlist out.
- A "confirm you're not a bot" answer from YouTube is no longer kept in the cache, so a video works
  again once YouTube lets the requests through.
- **From the YoutubeLocalProxy-Plus fork by ErikaXGH** (merged with its history), mostly for
  YouTube 14.38.53: playback speed and VR/360-degree playback, video size kept for non-16:9
  videos (issue #7), Library with recent history and shortcuts (issues #37, #38), comment posting
  and deletion, 2019 comment layout with replies, hearts and pinned comments, Inbox with
  notifications, community posts and polls, Trending icons from the real app (issue #26) and a
  Creator on the Rise shelf, Up next countdown and end screen, miniplayer, Autoplay settings,
  channel list and search channel cards. The fork's account notes are stored in a form Android 2.3
  can read.

## 0.61 - 2026-12-14

- **Invidious instances from the list are tried in a random order** for every video, instead of the
  one that last worked always going first. The load is spread over the whole list, so Google is
  less likely to block an instance. A manually entered instance is still tried first.

## 0.6 - 2026-12-14

- **YouTube 10.x:** 2015 home (newest subscription upload first, #PopularOnYouTube shelf, shelf
  subtitles, faster signed-in home), account tab with avatar, banner, notifications and playlists
  with counts, menus on every video, Play all, Return YouTube Dislike counts (on by default),
  comments under videos.
- **YouTube 4.x-5.x:** signed-in account feeds (uploads, favorites, ratings, playlists, edits),
  5.x "What to watch" home, video pages for signed-in apps; channel, playlist, captions, video info
  and redirect fixes; more reliable Invidious lookup.
- Playlist counts read in any language; old cached pages dropped.

## 0.41 - 2026-11-02

- **A list of Invidious instances** can be set in Settings -> Playback: a link to a JSON list (its
  `invidious` field), with `http://144.31.189.129/notPipe.json` filled in by default. For playback,
  muxing and audio the proxy tries the instances one after another - the one that last worked first,
  then the manually entered one, then the list - and skips any that does not answer in time or
  returns an error, so a dead instance no longer stops a video or a song from playing. Links an
  instance gives relative to itself are made absolute so they open.

## 0.4 - 2026-11-01

- **The old Google Play Music app plays again**, backed by YouTube Music. A separate **Play Music
  API** switch turns it on; the app (patched to reach this proxy) searches, browses Explore and
  plays, with the account token ignored so any signed-in account gets through.
- **Search and Explore come from YouTube Music**, not plain YouTube, so a result carries its real
  title, artist, album and square album art instead of a video thumbnail and an "official video"
  title.
- **The first play waits less.** The audio of the top search result is built ahead of the tap,
  the whole file is fetched once and remuxed from memory into the classic MP4 the old player can
  prepare, and a repeated request for the same track reuses that build.
- **Audio quality** is chosen in Settings -> Playback (high, normal or low); it sets the bitrate
  served for music and for background and audio-only play.
- The playback links of an Invidious instance are now fetched at the same time as YouTube's own
  answer instead of after it, the request log keeps 8 KB of a body instead of 48 KB, and the
  connection pool is large enough for the lookups a feed fans out to - so a video starts and a
  feed arrives sooner.
- **One screen and a Settings screen.** The app now shows the proxy switch and a way to its
  settings; the settings open as a list of categories - Playback, Watch page, Data, Storage - each of them a
  page of its own, and every category and every option says what it is for.
- **Less memory, fewer crashes on old phones.** How many lookups run at once and how many
  answers are kept are now read from the heap the phone gives the app, the proxy lets go of
  everything it holds when Android says it is short of memory, reading pages ahead can no longer
  hold up a request, and the answers kept on disk are written as bytes instead of base64 text.

- **Playlists play on.** A video opened from a playlist now comes with the whole queue, so the
  apps from version 12 show the list above the related videos, jump to an entry when it is
  tapped, and start the next one when a video ends.
- **Playing the next video by itself**, inside a playlist and, outside one, the first related
  video. It is turned on and off with the app's own **Autoplay** switch, in the "Up next" line
  above the related videos, which the apps from version 11 get.
- The buttons that step forwards and backwards beside the play button now appear only while a
  playlist is being played, as they do on YouTube.
- The apps from **version 14** get a **Download** button in the row under a video.
- The **home feed follows what has been searched for**: after three searches it is built out of
  them, the video last opened and the chart together, instead of the chart alone. What it is
  built from stays on the phone and **Clear cache** forgets it.
- **Select in app** no longer needs an Invidious instance: minting the token unlocks it too, the
  apps then get every quality YouTube has for a video, and the one chosen there is muxed out of
  YouTube's own streams instead of falling back to 360p.
- **A proof-of-origin token**, minted on the phone from Android 6 on: YouTube's own program is
  run in a hidden WebView and the token it mints goes with the player and media requests, which
  is what the server wants before it serves more than the first minute of a video.
- **Subtitles** can be turned off in Settings -> Watch page; a video no longer crashes the app
  from version 12 when it starts (the tracks were sent without the audio track they belong to).
- The Community tab loads ten posts instead of twenty and their pictures at the size the apps
  draw them, which is what made that tab crawl, and the proxy keeps its request threads between
  requests instead of starting one per connection.
- **Subtitles.** The player answer now carries the tracks of a video and they are served from
  the proxy at `/api/timedtext`, turned from what YouTube answers with today into the transcript
  these apps read; the same tracks are also served as the GData caption feed.
- A **Community tab** on channel pages for the apps from version 11: the posts of the channel,
  with their pictures, drawn by the view those apps use for comments.
- The comments scroll on for as long as YouTube has them, and reaching them no longer makes the
  phone stutter: pages are read from where the last one stopped instead of from the beginning,
  and the next page is read while the one on screen is being looked at.
- **Comments are on by default** and sit at the end of the watch page, under a "Comments" line of
  their own. The related videos then stay at one page: scrolling to the bottom of a video now
  arrives at the comments and goes on through them instead of loading more related videos.

## 0.3 - 2026-10-20

The release that serves the 2017 YouTube apps. Those apps (version 12 and up)
already understood most of what this proxy sent, but had no view for it, so
their screens stayed empty; they now get the pages they were written for.

### The 2017 apps (YouTube 12 and up)

- The classic **bottom bar** - Home, Trending, Library, Account - instead of the
  tab strip above the feed. It comes from the guide answer, so it appears on the
  next start of the app.
- A **watch page** with the title, the view count, the upload date, the
  description that opens, and the channel with its picture and a **SUBSCRIBE**
  button. The collapsed line shows the short subscriber count (390K), the
  expanded one the full number.
- **Home feed cards** as the app's own: a wide thumbnail, the title, the channel,
  views and age on a lighter line under it, and the channel picture beside them.
- **Comments** under the video, off by default - **Show comments** in the
  settings turns them on. Twenty per page, and the next ones load on scrolling.
- **Share** on the watch page opens the system share sheet with the video link.

### Lists that do not end

- **Search results, channel uploads and related videos** load the next page when
  the list is scrolled to its end, instead of stopping after the first twenty.
- **Search** answers with channels and playlists next to the videos.

### Playback

- An **Invidious instance** can be entered in the settings. With one set, the
  playback links come from it, which gives 720p with sound in a single file -
  the instance's links keep working past the first minute, which YouTube's own
  no longer do. Without an instance nothing changes.
- **Select in app**, a new playback format available while an instance is
  entered: the player answer lists every quality the video has (144p to 1080p)
  and the choice is made in the app's own quality menu. 360p comes straight from
  YouTube, the higher qualities are muxed by the proxy.
- The **original audio track** is used. A video with dubs lists one stream per
  language and the answer does not name them, so a Polish video used to play
  with its English AI dub.
- **Playing in the background** works again: the answer now carries the sound of
  the video as an adaptive stream, with the ranges and the length the background
  player needs. The apps used to stop at the lock screen with "No streaming data
  available for background playback" or "Audio not supported/available".

### Settings and speed

- A **Clear cache** button: it forgets the feeds, videos and search results kept
  on the phone, and keeps the settings. The settings screen scrolls, so the
  buttons at its bottom can be reached on a small screen.
- Answers are built from fewer lookups and cached in memory, feeds carry the
  channel pictures they already contain instead of asking for them one by one,
  and requests that cannot be read are answered instead of failing with HTTP 400.

## 0.21 and earlier

See the commit history: the protobuf Innertube API for the 2015-2016 apps,
HTTPS on rooted devices, playlists, Shorts in uploads, the activity feed,
search paging and the live Most Popular feed.
