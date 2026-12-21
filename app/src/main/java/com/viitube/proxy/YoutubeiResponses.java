package com.viitube.proxy;

import com.viitube.proxy.proto.AndroidFullNextProto;
import com.viitube.proxy.proto.LikeProto;
import com.viitube.proxy.proto.AndroidGuideProto;
import com.viitube.proxy.proto.AndroidPlayerProto;
import com.viitube.proxy.proto.AndroidResolveProto;
import com.viitube.proxy.proto.AndroidSearchProto;
import com.viitube.proxy.proto.VideoListProto;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Builds the protobuf answers of the Innertube API used by the 2015-2016 YouTube Android apps
 * (/youtubei/v1/browse, next, player, search, guide, navigation/resolve_url). The message
 * layouts and the values the apps expect come from the gdatav2innertube server; this class only
 * turns data into messages and does no network access, so it can be tested on a desktop JVM.
 */
final class YoutubeiResponses {

    static final String DEFAULT_AVATAR = "https://yt3.ggpht.com/a/default-user=s88-c-k-c0x00ffffff-no-rj";

    /**
     * Apps from this version on get the classic bottom bar (Home, Trending, Library, Account)
     * instead of tabs above the feed, and the watch page of the 2017 apps.
     */
    static final int PIVOT_BAR_VERSION = 12;

    // IconType values of the 2017 apps (the enum of YouTube 12.45.56). Only the ones the app has
    // a drawable for are used; it draws an unknown icon as an empty image.
    private static final int ICON_MIX = 17;
    private static final int ICON_DISLIKE = 51;
    private static final int ICON_TAB_TRENDING = 67;
    private static final int ICON_TAB_ACCOUNT = 69;
    private static final int ICON_LIKE = 160;
    private static final int ICON_LIKE_SELECTED = 301;
    private static final int ICON_DISLIKE_SELECTED = 302;
    /** SHARE_ARROW: the curved arrow (ic_share); SHARE (48) is the three dots instead. */
    private static final int ICON_SHARE = 100;
    private static final int ICON_ADDTO = 46;
    private static final int ICON_PLAYLIST_ADD_CHECK = 212;
    /** The circled arrow of the Download button, which the apps from version 14 have a row for. */
    private static final int ICON_DOWNLOAD = 147;
    /** The bottom bar's own icons */
    private static final int ICON_PIVOT_SUBSCRIPTIONS = 408;
    private static final int ICON_PIVOT_HOME = 406;
    private static final int ICON_PIVOT_TRENDING = 407;
    private static final int ICON_PIVOT_LIBRARY = 410;
    private static final int ICON_PIVOT_INBOX = 534;

    private YoutubeiResponses() { }

    // ------------------------------------------------------------------ text formatting

    /**
     * The language of the response being built, set once per request from the phone's language, so
     * the labels the proxy writes itself (not the data YouTube sends) match the rest of the app.
     */
    private static final ThreadLocal<String> LANGUAGE = new ThreadLocal<String>();

    /** The app version of this request's thread, for what only some versions understand. */
    private static final ThreadLocal<Integer> CLIENT_VERSION = new ThreadLocal<Integer>();
    private static final ThreadLocal<String> CLIENT_VERSION_FULL = new ThreadLocal<String>();

    static void setClientVersion(int major, String version) {
        CLIENT_VERSION.set(major);
        CLIENT_VERSION_FULL.set(version);
    }

    static boolean isClient143853() {
        return "14.38.53".equals(CLIENT_VERSION_FULL.get());
    }

    static boolean supportsNativeCommunityPosts() {
        return isClient143853() || "15.33.34".equals(CLIENT_VERSION_FULL.get());
    }

    static boolean useModernFeedLayout() {
        Integer major = CLIENT_VERSION.get();
        return major != null && major >= 13;
    }

    /** The share intent endpoint (106983893) came with 11.x; 10.x leaves such an item dead. */
    private static boolean shareIntentKnown() {
        Integer major = CLIENT_VERSION.get();
        return major == null || major >= 11;
    }

    static void setLanguage(String hl) {
        LANGUAGE.set(hl == null ? "" : hl.toLowerCase(Locale.US));
    }

    private static boolean isPolish() {
        String language = LANGUAGE.get();
        return language != null && language.startsWith("pl");
    }

    /** One of the fixed labels the proxy writes, in the request's language (English otherwise). */
    static String tr(String english) {
        if (!isPolish()) return english;
        if ("Sort by".equals(english)) return "Sortuj według";
        if ("What to Watch".equals(english)) return "Polecane";
        if ("History".equals(english)) return "Historia";
        if ("Recent".equals(english)) return "Ostatnio oglądane";
        if ("Recently added".equals(english)) return "Ostatnio dodane";
        if ("Save video to...".equals(english)) return "Zapisz film w...";
        if ("NEW PLAYLIST".equals(english)) return "NOWA PLAYLISTA";
        if ("Saved".equals(english)) return "Zapisano";
        if ("Save".equals(english)) return "Zapisz";
        if ("Downloads".equals(english)) return "Pobrane";
        if ("20 recommendations".equals(english)) return "20 polecanych";
        if ("Purchases".equals(english)) return "Zakupy";
        if ("Popular on YouTube".equals(english)) return "Popularne w YouTube";
        if ("Recommended".equals(english)) return "Polecane";
        if ("Latest from".equals(english)) return "Najnowsze od";
        if ("My videos".equals(english)) return "Moje filmy";
        if ("Notifications".equals(english)) return "Powiadomienia";
        if ("Comments".equals(english)) return "Komentarze";
        if ("Comments on".equals(english)) return "Komentarze do";
        if ("Comments are turned off.".equals(english)) return "Komentarze są wyłączone.";
        if ("Highlighted comment".equals(english)) return "Wyróżniony komentarz";
        if ("Highlighted reply".equals(english)) return "Wyróżniona odpowiedź";
        if ("Couldn't load the remaining comments.".equals(english))
            return "Nie udało się wczytać pozostałych komentarzy.";
        if ("Remember to keep comments respectful and to follow our ".equals(english))
            return "Pamiętaj o szacunku w komentarzach i przestrzeganiu naszych ";
        if ("Community Guidelines".equals(english)) return "Wytycznych dla społeczności";
        if ("Inbox".equals(english)) return "Skrzynka odbiorcza";
        if ("Messages".equals(english)) return "Wiadomości";
        if ("Friends".equals(english)) return "Znajomi";
        if ("Your shared videos will show up here.".equals(english))
            return "Tutaj pojawią się udostępnione filmy.";
        if ("Messages on YouTube will be going away after 18 September 2019".equals(english))
            return "Wiadomości w YouTube zostaną wyłączone po 18 września 2019 r.";
        if ("LEARN MORE".equals(english)) return "WIĘCEJ INFORMACJI";
        if ("Notifications are not available here.".equals(english))
            return "Powiadomienia nie są tutaj dostępne.";
        if ("Activity".equals(english)) return "Aktywność";
        if ("Activity is not available here.".equals(english)) return "Aktywność nie jest tutaj dostępna.";
        if ("Sign in to see notifications".equals(english)) return "Zaloguj się, aby zobaczyć powiadomienia";
        if ("Recommended channel for you".equals(english)) return "Polecany kanał dla Ciebie";
        if ("Best of YouTube".equals(english)) return "Najlepsze w YouTube";
        if ("Upload".equals(english)) return "Prześlij";
        if ("Save to playlist".equals(english)) return "Zapisz na playliście";
        if ("Play all".equals(english)) return "Odtwórz wszystko";
        if ("Videos only".equals(english)) return "Tylko filmy";
        if ("Music".equals(english)) return "Muzyka";
        if ("Music app".equals(english)) return "Aplikacja YouTube Music";
        if ("No videos found".equals(english)) return "Nie znaleziono filmów";
        if ("Subscriptions".equals(english)) return "Subskrypcje";
        if ("Don't miss new videos".equals(english)) return "Nie przegap nowych filmów";
        if ("Sign in to see updates from your favourite YouTube channels".equals(english))
            return "Zaloguj się, aby zobaczyć nowości z ulubionych kanałów YouTube";
        if ("SIGN IN".equals(english)) return "ZALOGUJ SIĘ";
        if ("No subscription videos available.".equals(english)) return "Brak dostępnych filmów z subskrypcji.";
        if ("ALL".equals(english)) return "WSZYSTKIE";
        if ("Gaming".equals(english)) return "Gry";
        if ("News".equals(english)) return "Wiadomości";
        if ("Movies".equals(english)) return "Filmy";
        if ("Top comments".equals(english)) return "Najlepsze komentarze";
        if ("Add a public comment...".equals(english)) return "Dodaj publiczny komentarz...";
        if ("Add a public reply...".equals(english)) return "Dodaj publiczną odpowiedź...";
        if ("Newest first".equals(english)) return "Najpierw najnowsze";
        if ("Playlists".equals(english)) return "Playlisty";
        if ("New playlist".equals(english)) return "Nowa playlista";
        if ("Watch later".equals(english)) return "Do obejrzenia";
        if ("Liked videos".equals(english)) return "Filmy, które mi się podobają";
        if ("Search".equals(english)) return "Szukaj";
        if ("My channel".equals(english)) return "Mój kanał";
        if ("Your channel".equals(english)) return "Twój kanał";
        if ("Account".equals(english)) return "Konto";
        if ("Time watched".equals(english)) return "Czas oglądania";
        if ("Get YouTube TV".equals(english)) return "Wypróbuj YouTube TV";
        if ("Manage your Google Account".equals(english)) return "Zarządzaj kontem Google";
        if ("Privacy Policy".equals(english)) return "Polityka prywatności";
        if ("Terms of Service".equals(english)) return "Warunki korzystania z usługi";
        if ("Get YouTube Premium".equals(english)) return "Kup YouTube Premium";
        if ("Paid memberships".equals(english)) return "Płatne subskrypcje";
        if ("Turn on Incognito".equals(english)) return "Włącz tryb incognito";
        if ("Terms & privacy policy".equals(english)) return "Warunki i polityka prywatności";
        if ("Help & feedback".equals(english)) return "Pomoc i opinie";
        if ("Create".equals(english)) return "Utwórz";
        if ("Video".equals(english)) return "Film";
        if ("Live".equals(english)) return "Na żywo";
        if ("Story".equals(english)) return "Relacja";
        if ("Post".equals(english)) return "Post";
        if ("Switch account".equals(english)) return "Przełącz konto";
        if ("Settings".equals(english)) return "Ustawienia";
        if ("Sign out".equals(english)) return "Wyloguj się";
        if ("Uploads".equals(english)) return "Przesłane";
        if ("Most popular".equals(english)) return "Najpopularniejsze";
        if ("Date added (oldest)".equals(english)) return "Data dodania (najstarsze)";
        if ("Date added (newest)".equals(english)) return "Data dodania (najnowsze)";
        if ("views".equals(english)) return "wyświetleń";
        if ("view".equals(english)) return "wyświetlenie";
        if ("All".equals(english)) return "Wszystkie";
        if ("Related".equals(english)) return "Podobne";
        if ("From".equals(english)) return "Od";
        if ("Recently uploaded".equals(english)) return "Ostatnio przesłane";
        if ("Up next".equals(english)) return "Następny";
        if ("Cancel".equals(english)) return "Anuluj";
        if ("Play now".equals(english)) return "Odtwórz teraz";
        if ("Comments".equals(english)) return "Komentarze";
        if ("Autoplay".equals(english)) return "Autoodtwarzanie";
        if ("Like".equals(english)) return "Lubię";
        if ("Dislike".equals(english)) return "Nie lubię";
        if ("Share".equals(english)) return "Udostępnij";
        if ("Copy link".equals(english)) return "Kopiuj link";
        if ("Download".equals(english)) return "Pobierz";
        if ("likes".equals(english)) return "polubień";
        if ("About".equals(english)) return "Informacje";
        if ("Channels".equals(english)) return "Kanały";
        if ("This channel doesn't feature any other channels.".equals(english))
            return "Ten kanał nie poleca żadnych innych kanałów.";
        if ("Couldn't load featured channels.".equals(english))
            return "Nie udało się załadować polecanych kanałów.";
        if ("dislikes".equals(english)) return "nie lubi\u0119";
        if ("comments".equals(english)) return "komentarzy";
        return english;
    }

    /** "1.2M views", like formatViewCount() in the reference server. */
    static String shortCount(long count, String unit) {
        unit = tr(unit);
        if (count >= 1_000_000_000L) return oneDecimal(count / 1_000_000_000d) + "B " + unit;
        if (count >= 1_000_000L) return oneDecimal(count / 1_000_000d) + "M " + unit;
        if (count >= 1_000L) return oneDecimal(count / 1_000d) + "K " + unit;
        return count + " " + unit;
    }

    /** "1.2M", the label YouTube put on the like button. */
    static String shortNumber(long count) {
        return shortCount(count, "").trim();
    }

    private static String oneDecimal(double value) {
        String text = String.format(Locale.US, "%.1f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    /** "1,234,567 views" / "1 view", the long form YouTube showed under videos. */
    static String fullCount(long count, String singular, String plural) {
        return String.format(Locale.US, "%,d", count) + " " + tr(count == 1 ? singular : plural);
    }

    static long parseCount(String value) {
        try {
            return Long.parseLong(InnertubeEndpoint.numericCount(value));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** m:ss or h:mm:ss; empty when the length is unknown (live streams). */
    static String lengthText(String duration) {
        int seconds = InnertubeEndpoint.durationSecondsPublic(duration);
        if (seconds <= 0) return "";
        int hours = seconds / 3600;
        int minutes = seconds % 3600 / 60;
        int rest = seconds % 60;
        if (hours > 0) return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, rest);
        return String.format(Locale.US, "%d:%02d", minutes, rest);
    }

    /** "3 days ago" for feed items; YouTube's relative labels are passed through. */
    static String relativeTime(String published, long now) {
        if (published == null || published.trim().isEmpty()) return "";
        String text = published.trim();
        // Related videos use compact labels ("1d ago", "2mo ago"); the apps showed "1 day ago".
        boolean compact = COMPACT_AGE.matcher(text).matches();
        if (!compact && !text.matches("\\d{4}-\\d{2}-\\d{2}.*")) return text;
        long time = parseAtomDate(InnertubeEndpoint.toAtomDate(text));
        if (time <= 0) return "";
        long minutes = Math.max(0, (now - time) / 60_000L);
        if (minutes < 60) return ago(Math.max(1, minutes), "minute");
        long hours = minutes / 60;
        if (hours < 24) return ago(hours, "hour");
        long days = hours / 24;
        if (days < 7) return ago(days, "day");
        if (days < 30) return ago(days / 7, "week");
        if (days < 365) return ago(days / 30, "month");
        return ago(days / 365, "year");
    }

    private static final java.util.regex.Pattern COMPACT_AGE =
            java.util.regex.Pattern.compile("\\d+\\s*(?:s|m|h|d|w|mo|y) ago");

    /** "3 days ago" / "3 dni temu": the number, the unit, and the "ago" word, in the app's language. */
    private static String ago(long amount, String unit) {
        if (isPolish()) {
            String pl;
            if ("minute".equals(unit)) pl = "min";
            else if ("hour".equals(unit)) pl = "godz.";
            else if ("day".equals(unit)) pl = amount == 1 ? "dzień" : "dni";
            else if ("week".equals(unit)) pl = "tyg.";
            else if ("month".equals(unit)) pl = "mies.";
            else if (amount == 1) pl = "rok";
            else pl = amount % 10 >= 2 && amount % 10 <= 4 && (amount % 100 < 12 || amount % 100 > 14)
                    ? "lata" : "lat";
            return amount + " " + pl + " temu";
        }
        return amount + " " + unit + (amount == 1 ? "" : "s") + " ago";
    }

    /** "Published on Oct 3, 2024" from an ISO date, or from YouTube's own date label. */
    static String publishedOn(String published, String dateText) {
        if (published != null && published.matches("\\d{4}-\\d{2}-\\d{2}.*")) {
            long time = parseAtomDate(InnertubeEndpoint.toAtomDate(published));
            if (time > 0) {
                SimpleDateFormat format = new SimpleDateFormat("MMM d, yyyy", Locale.US);
                format.setTimeZone(TimeZone.getTimeZone("UTC"));
                return "Published on " + format.format(new java.util.Date(time));
            }
        }
        if (dateText != null && !dateText.isEmpty()) {
            return dateText.matches("[A-Z][a-z]{2} \\d{1,2}, \\d{4}") ? "Published on " + dateText : dateText;
        }
        return "";
    }

    private static long parseAtomDate(String atom) {
        try {
            return InnertubeEndpoint.ATOM_DATE.get().parse(atom).getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    private static String hqThumbnail(String videoId) {
        return "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
    }

    /** The wide picture the feed cards show; YouTube falls back to the smaller file itself. */
    private static String maxresThumbnail(String videoId) {
        return "https://i.ytimg.com/vi/" + videoId + "/maxresdefault.jpg";
    }

    private static String avatarOrDefault(String avatar) {
        return avatar == null || avatar.isEmpty() ? DEFAULT_AVATAR : avatar;
    }

    /**
     * The same picture at 240 px: YouTube's avatar addresses carry their size ("=s88-c-k-..." or
     * "/s88-c-k/"), and the channel header otherwise scales up an 88 px one.
     */
    static String largeAvatar(String url) {
        if (url == null) return "";
        return url.replaceFirst("([=/])s\\d+(-|$|/)", "$1s240$2");
    }

    // ------------------------------------------------------------------ browse (video_list_proto)

    /** A line the app draws in bold, like the subscribe button's own label. */
    private static VideoListProto.TextRuns browseRunsBold(String text) {
        return new VideoListProto.TextRuns().addRun(
                new VideoListProto.TextRuns.TextRun().setText(text).setBold(1));
    }

    private static VideoListProto.TextRuns browseRuns(String text) {
        return new VideoListProto.TextRuns().addRun(new VideoListProto.TextRuns.TextRun().setText(text));
    }

    private static VideoListProto.Thumbnails browseThumbnails(String url, int width, int height) {
        return new VideoListProto.Thumbnails().addThumb(new VideoListProto.Thumbnails.Thumbnail()
                .setUrl(url).setWidth(width).setHeight(height));
    }

    private static VideoListProto.BrowseNavigation browseNavigation(String browseId, String params,
                                                                   String canonicalBaseUrl) {
        VideoListProto.BrowseNavigation.BrowseData data = new VideoListProto.BrowseNavigation.BrowseData()
                .setBrowseId(browseId);
        if (params != null && !params.isEmpty()) data.setParams(params);
        if (canonicalBaseUrl != null && !canonicalBaseUrl.isEmpty()) data.setCanonicalBaseUrl(canonicalBaseUrl);
        return new VideoListProto.BrowseNavigation().setData(data);
    }

    private static VideoListProto.AuthorData browseAuthor(String name, String channelId) {
        VideoListProto.AuthorData.AuthorDataContent content = new VideoListProto.AuthorData.AuthorDataContent()
                .setAuthorDisplayName(name);
        if (channelId != null && !channelId.isEmpty()) {
            content.setNavigation(browseNavigation(channelId, null, "/channel/" + channelId));
        }
        return new VideoListProto.AuthorData().setAc(content);
    }

    /** generateVideo() of the reference server. */
    static VideoListProto.CompactVideoRenderer browseVideo(InnertubeEndpoint.Video video,
                                                          String authorAvatar, long now) {
        long views = parseCount(video.views);
        VideoListProto.AuthorData author = browseAuthor(video.channel, video.channelId);
        return new VideoListProto.CompactVideoRenderer()
                .setRawMenu(videoMenu(video.id, video.title))
                .setVideoId(video.id)
                .setThumblist(browseThumbnails(hqThumbnail(video.id), 480, 360))
                .setTitleData(browseRuns(video.title))
                .setPublishedTimeText(browseRuns(relativeTime(video.published, now)))
                .setViewCountText(browseRuns(fullCount(views, "view", "views")))
                .setLengthText(browseRuns(lengthText(video.duration)))
                .setShortViewCounts(browseRuns(shortCount(views, "views")))
                .setShortAuthorData(author)
                .setLongAuthorData(author)
                .setNavData(new VideoListProto.NavigationData().setNavProperties(
                        new VideoListProto.NavigationData.NavData().setNavId(video.id)))
                .setAuthorAvatar(browseThumbnails(avatarOrDefault(authorAvatar), 88, 88));
    }

    /** generatePlaylist() of the reference server. */
    static VideoListProto.PlaylistRenderer browsePlaylist(String id, String title, String author,
                                                         String authorId, String count,
                                                         String firstVideoId, String thumbnail) {
        String thumbUrl = firstVideoId != null && !firstVideoId.isEmpty() ? hqThumbnail(firstVideoId)
                : thumbnail != null && !thumbnail.isEmpty() ? InnertubeEndpoint.absoluteUrl(thumbnail)
                : DEFAULT_AVATAR;
        VideoListProto.AuthorData owner = browseAuthor(author, authorId);
        String videoCount = count + " videos";
        return new VideoListProto.PlaylistRenderer()
                .setId(id)
                .setPlaylistName(browseRuns(title))
                .setThumbnail(browseThumbnails(thumbUrl, 480, 360))
                .setSeparatedThumbnail(browseThumbnails(thumbUrl, 480, 360))
                .setShortOwner(owner)
                .setLongOwner(owner)
                .setVideoCount(browseRuns(videoCount))
                .setVideoCount2(browseRuns(videoCount))
                .setPlaylistBrowse(browseNavigation("VL" + id, null, null))
                .setBareVideoCount(browseRuns(count))
                .setWebUrl("https://www.youtube.com/playlist?list=" + id);
    }

    private static VideoListProto.Root browseRoot() {
        VideoListProto.Root.ContextType.ClientType client = new VideoListProto.Root.ContextType.ClientType()
                .setService(6)
                .addParam(new VideoListProto.Root.ContextType.ClientType.ClientParam()
                        .setName("client.name").setValue("ANDROID"))
                .addParam(new VideoListProto.Root.ContextType.ClientType.ClientParam()
                        .setName("client.version").setValue("1.0"));
        return new VideoListProto.Root().addContext(new VideoListProto.Root.ContextType()
                .addClient(client).setMaxAgeSeconds(300));
    }

    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs tab(
            String identifier, String title, boolean selected, int icon,
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                    .ContentEntry.ContentData.ContentActualData content) {
        return tab(identifier, title, selected, icon, content, null);
    }

    /**
     * One tab. With a continuation token the app loads the next entries when the list is
     * scrolled to its end and sends the token back with the browse request.
     */
    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs tab(
            String identifier, String title, boolean selected, int icon,
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                    .ContentEntry.ContentData.ContentActualData content, String continuationToken) {
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer renderer =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer()
                        .addContentsEntry(new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer
                                .Tabs.TabRenderer.ContentEntry().addContentArray(
                                        sectionList(content, continuationToken)))
                        .setSelected(selected ? 1 : 0)
                        .setTabIdentifier(identifier)
                        .setTabTitle(title);
        if (icon > 0) {
            renderer.addIconData(new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer
                    .Tabs.TabRenderer.Icon().setIconType(icon));
        }
        return new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs().addTabRender(renderer);
    }

    /** The section list of a tab, with the token for its next page when there is one. */
    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData sectionList(
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData.ContentActualData content, String continuationToken) {
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData data =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData().addC(content);
        if (continuationToken != null && !continuationToken.isEmpty()) {
            data.addLoadCommand(new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData.LoadData().addNext(
                    new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData.LoadData.NextContinuationData()
                            .setToken(continuationToken)));
        }
        return data;
    }

    /** One item section holding every video, as the channel tabs and their next pages use. */
    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData.ContentActualData videoSection(
            List<InnertubeEndpoint.Video> videos, String authorAvatar, long now) {
        VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer();
        for (InnertubeEndpoint.Video video : videos) {
            section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                    .addVideo(browseVideo(video, authorAvatar, now)));
        }
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData.ContentActualData content = tabContent();
        content.addSection(section);
        return content;
    }

    /**
     * The answer to a browse request with a continuation token: more videos for the list the app
     * is showing, and the token for the page after them.
     */
    static byte[] browseVideosContinuation(List<InnertubeEndpoint.Video> videos, String authorAvatar,
                                           long now, String continuationToken) {
        return new VideoListProto.Root().setContinuation(new VideoListProto.Root.ContinuationContents()
                .addSectionListContinuation(sectionList(videoSection(videos, authorAvatar, now),
                        continuationToken))).toByteArray();
    }

    /** Sort parameter of a channel browse: opens the Videos tab in that order (see YoutubeiEndpoint). */
    static final String SORT_PARAMS = "vtpsort:";

    /**
     * The Videos tab's "Sort by" menu: newest first, most popular, oldest first; each choice opens
     * the channel again with its Videos tab sorted that way.
     */
    static com.viitube.proxy.proto.SortMenuProto sortMenu(String channelId, int selected) {
        com.viitube.proxy.proto.ProtoMessage[] endpoints = new com.viitube.proxy.proto.ProtoMessage[3];
        for (int i = 0; i < 3; i++) endpoints[i] = browseNavigation(channelId, SORT_PARAMS + i, "/channel/" + channelId);
        return new com.viitube.proxy.proto.SortMenuProto(tr("Sort by"),
                new String[]{tr("Date added (newest)"), tr("Most popular"), tr("Date added (oldest)")},
                endpoints, selected);
    }

    /** Videos for a reloaded or continued Videos tab, with the sort menu when it was reloaded. */
    static byte[] browseVideosContinuation(List<InnertubeEndpoint.Video> videos, String authorAvatar,
                                           long now, String continuationToken,
                                           com.viitube.proxy.proto.ProtoMessage sortMenu) {
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData data = sectionList(videoSection(videos, authorAvatar, now),
                continuationToken);
        if (sortMenu != null) data.getC(0).getSection(0).setHeader(sortMenu);
        return new VideoListProto.Root().setContinuation(new VideoListProto.Root.ContinuationContents()
                .addSectionListContinuation(data)).toByteArray();
    }

    /** More posts of a channel's Community tab, as the answer to a continuation request. */
    static byte[] communityContinuation(List<ChannelEndpoint.Post> posts, String continuationToken) {
        VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer();
        for (ChannelEndpoint.Post post : posts) {
            section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                    .addPost(communityPost(post)));
        }
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData content = tabContent();
        content.addSection(section);
        return new VideoListProto.Root().setContinuation(new VideoListProto.Root.ContinuationContents()
                .addSectionListContinuation(sectionList(content, continuationToken))).toByteArray();
    }

    /** More playlists of a channel, as the answer to a continuation request. */
    static byte[] playlistsContinuation(List<ChannelEndpoint.PlaylistSummary> playlists,
                                        String channelName, String channelId,
                                        String continuationToken) {
        VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer();
        for (ChannelEndpoint.PlaylistSummary playlist : playlists) {
            section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents().addPlaylist(
                    browsePlaylist(playlist.id, playlist.title, channelName, channelId,
                            playlist.count, playlist.firstVideoId, playlist.thumbnail)));
        }
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData content = tabContent();
        content.addSection(section);
        return new VideoListProto.Root().setContinuation(new VideoListProto.Root.ContinuationContents()
                .addSectionListContinuation(sectionList(content, continuationToken))).toByteArray();
    }

    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData tabContent() {
        return new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData();
    }

    /**
     * The card the 2017 apps show in the home and Trending feeds: a wide thumbnail with the
     * duration over it, the title under it and one line of "Channel - views - age". The compact
     * renderer below is what the 2015-2016 apps use, and it is what those feeds keep.
     */
    static VideoListProto.VideoWithContextRenderer browseFeedVideo(InnertubeEndpoint.Video video,
                                                                   String authorAvatar, long now) {
        StringBuilder byline = new StringBuilder();
        if (!video.channel.isEmpty()) byline.append(video.channel);
        long views = parseCount(video.views);
        if (views > 0) {
            if (byline.length() > 0) byline.append(" \u2022 ");
            byline.append(shortCount(views, "views"));
        }
        String age = relativeTime(video.published, now);
        if (!age.isEmpty()) {
            if (byline.length() > 0) byline.append(" \u2022 ");
            byline.append(age);
        }
        VideoListProto.VideoWithContextRenderer card = new VideoListProto.VideoWithContextRenderer()
                .setVideoId(video.id)
                .setTitle(browseRuns(video.title))
                .setByline(browseRuns(byline.toString()))
                // maxresdefault first; not every upload has one, and the smaller file listed
                // after it is what the app loads when the big one is missing.
                .setThumbnail(new VideoListProto.Thumbnails()
                        .addThumb(new VideoListProto.Thumbnails.Thumbnail()
                                .setUrl(maxresThumbnail(video.id)).setWidth(1280).setHeight(720))
                        .addThumb(new VideoListProto.Thumbnails.Thumbnail()
                                .setUrl(hqThumbnail(video.id)).setWidth(480).setHeight(360)))
                .setNavData(new VideoListProto.NavigationData().setNavProperties(
                        new VideoListProto.NavigationData.NavData().setNavId(video.id)));
        if (useModernFeedLayout()) {
            // 14.38.53 maps style 5 to video_with_context_full_bleed_isolated.
            card.setCardStyle(new VideoListProto.VideoWithContextRenderer.Style().setType(5));
            card.setRawMenu(videoMenu(video.id, video.title));
        }
        VideoListProto.VideoWithContextRenderer.ChannelAvatar.Avatar avatar =
                new VideoListProto.VideoWithContextRenderer.ChannelAvatar.Avatar()
                        .setThumbnail(browseThumbnails(avatarOrDefault(
                                video.channelAvatar.isEmpty() ? authorAvatar : video.channelAvatar),
                                88, 88));
        if (!video.channelId.isEmpty()) {
            avatar.setNavigation(browseNavigation(video.channelId, null, "/channel/" + video.channelId));
        }
        card.setAvatar(new VideoListProto.VideoWithContextRenderer.ChannelAvatar().addImage(avatar));
        String length = lengthText(video.duration);
        if (!length.isEmpty()) {
            card.setDuration(browseRuns(length));
            card.addOverlay(new VideoListProto.VideoWithContextRenderer.Overlays().addTime(
                    new VideoListProto.VideoWithContextRenderer.Overlays.TimeStatus()
                            .addText(browseRuns(length))));
        }
        return card;
    }

    static byte[] autoplaySettings() {
        if (!isClient143853()) return new byte[0];
        com.viitube.proxy.proto.ProtoWriter section = new com.viitube.proxy.proto.ProtoWriter();
        section.writeBytes(2, formattedBytes(tr("Autoplay")));
        com.viitube.proxy.proto.ProtoWriter next = new com.viitube.proxy.proto.ProtoWriter();
        next.writeBytes(2, formattedBytes(tr("Autoplay next video")));
        next.writeBytes(3, formattedBytes(tr("When you finish a video, another plays automatically")));
        next.writeBytes(5, nativeSettingEndpoint(29, true));
        section.writeBytes(3, rawField(61331416, next.toByteArray()));

        com.viitube.proxy.proto.ProtoWriter home = new com.viitube.proxy.proto.ProtoWriter();
        home.writeBytes(2, formattedBytes(tr("Autoplay on Home")));
        home.writeBytes(3, formattedBytes(tr("Videos play with sound off as you browse Home feed")));
        String[] labels = {"Always on", "Wi-Fi only", "Off"};
        for (int i = 0; i < labels.length; i++) {
            com.viitube.proxy.proto.ProtoWriter option = new com.viitube.proxy.proto.ProtoWriter();
            option.writeString(1, tr(labels[i]));
            option.writeString(2, Integer.toString(i + 1));
            option.writeBytes(4, nativeSettingEndpoint(97, i == 0));
            home.writeBytes(4, rawField(64166933, option.toByteArray()));
        }
        section.writeBytes(3, rawField(61321220, home.toByteArray()));
        // SettingsActivity maps raw category 10057 to its AutoplayPrefsFragment (10058).
        section.writeInt32(4, 10057);
        byte[] category = rawField(66930374, section.toByteArray());
        com.viitube.proxy.proto.ProtoWriter response = new com.viitube.proxy.proto.ProtoWriter();
        response.writeBytes(6, category);
        // Signed-out/offline settings use the second list, with the same native category.
        response.writeBytes(7, category);
        return response.toByteArray();
    }

    private static byte[] nativeSettingEndpoint(int id, boolean value) {
        com.viitube.proxy.proto.ProtoWriter key = new com.viitube.proxy.proto.ProtoWriter();
        key.writeInt32(1, id);
        com.viitube.proxy.proto.ProtoWriter setting = new com.viitube.proxy.proto.ProtoWriter();
        setting.writeBytes(1, key.toByteArray());
        setting.writeBool(2, value);
        return rawField(81212182, rawField(1, setting.toByteArray()));
    }

    private static void addFeedCard(VideoListProto.ItemSectionRenderer.IcsContents item,
                                    VideoListProto.VideoWithContextRenderer card) {
        if (!isClient143853() || !card.hasDuration() || card.getVideoId().isEmpty()) {
            item.addFeedVideo(card);
            return;
        }
        VideoListProto.VideoWithContextRenderer.ChannelAvatar.Avatar avatar = card.getAvatar().getImage(0);
        com.viitube.proxy.proto.ProtoWriter metadata = new com.viitube.proxy.proto.ProtoWriter();
        metadata.writeMessage(1, card.getTitle());
        metadata.writeMessage(2, card.getByline());
        metadata.writeMessage(4, avatar.getThumbnail());
        if (avatar.hasNavigation()) metadata.writeMessage(5, avatar.getNavigation());
        if (card.getRawMenu() != null) metadata.writeBytes(8, card.getRawMenu());

        com.viitube.proxy.proto.ProtoWriter preview = new com.viitube.proxy.proto.ProtoWriter();
        preview.writeMessage(1, card.getThumbnail());
        preview.writeMessage(2, card.getDuration());
        preview.writeBytes(3, rawField(83784541, metadata.toByteArray()));
        preview.writeMessage(6, card.getNavData()); // Tap to watch.
        preview.writeString(7, card.getVideoId());
        preview.writeMessage(8, card.getNavData()); // Inline playback endpoint.
        for (VideoListProto.VideoWithContextRenderer.Overlays overlay : card.getOverlayList()) {
            preview.writeMessage(12, overlay);
        }
        // Mode 3 selects INLINE_MUTED, whose controls own the animated bars and countdown.
        com.viitube.proxy.proto.ProtoWriter mode = new com.viitube.proxy.proto.ProtoWriter();
        mode.writeInt32(1, 3);
        preview.writeBytes(13, mode.toByteArray());
        item.setInlinePlayback(preview.toByteArray());
    }

    /** One item section per video, as on the reference server's home and trending tabs. */
    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData videoSections(List<InnertubeEndpoint.Video> videos,
                                                                       long now) {
        return videoSections(videos, now, false, NO_AVATARS);
    }

    private static final java.util.Map<String, String> NO_AVATARS =
            java.util.Collections.unmodifiableMap(new java.util.HashMap<String, String>());

    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData videoSections(List<InnertubeEndpoint.Video> videos,
                                                                      long now, boolean feedCards,
                                                                      java.util.Map<String, String> avatars) {
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData content = tabContent();
        for (InnertubeEndpoint.Video video : videos) {
            VideoListProto.ItemSectionRenderer.IcsContents item =
                    new VideoListProto.ItemSectionRenderer.IcsContents();
            if (feedCards) addFeedCard(item, browseFeedVideo(video, avatars.get(video.channelId), now));
            else item.addVideo(browseVideo(video, null, now));
            content.addSection(new VideoListProto.ItemSectionRenderer().addIcsContent(item));
        }
        return content;
    }

    private static byte[] finishBrowse(VideoListProto.Root root,
                                       VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs,
                                       VideoListProto.Root.HeaderRender header) {
        root.addContents(new VideoListProto.Root.ResponseBody().addBrowseData(tabs));
        if (header != null) root.addHeader(header);
        return root.toByteArray();
    }

    private static VideoListProto.Root.HeaderRender textHeader(String text) {
        return new VideoListProto.Root.HeaderRender().addContent(
                new VideoListProto.Root.HeaderRender.HeaderContent().addText(browseRuns(text)));
    }

    /**
     * FEwhat_to_watch. Apps from version 12 get a single Home tab, because they navigate with
     * the bottom bar of the guide response and leave out the tab strip when a browse answer has
     * one tab; version 11 shows tabs (Home, Trending, Account) above the feed, and older ones
     * get Home and Music tabs under a "What to watch" header.
     */
    /** What the 10.x tabs show besides the feed: the signed-in account's own things. */
    static final class HomeExtras {
        List<String> topics = new java.util.ArrayList<String>();
        String selectedTopic = "";
        boolean showHomeShortcuts = true;
        List<ChannelEndpoint.Post> posts = new java.util.ArrayList<ChannelEndpoint.Post>();
        /** The subscriptions feed (Subscriptions tab, channel shelves of Home). */
        List<InnertubeEndpoint.Video> subscriptionVideos = new java.util.ArrayList<InnertubeEndpoint.Video>();
        /** {id, name, avatar} of the subscribed channels: the bar over Subscriptions. */
        List<String[]> channels = new java.util.ArrayList<String[]>();
        /** The account's playlists {id, title, count, thumbnail...}, as library() takes them. */
        List<String[]> playlists = new java.util.ArrayList<String[]>();
        /** The account's channel (My videos), or empty. */
        String ownChannel = "";
        /** Header of the Account tab: the account's name, picture and channel banner. */
        String accountName = "";
        String accountPhoto = "";
        String accountBanner = "";
        /** Second shelf of Home: the chart, under the #PopularOnYouTube channel. */
        List<InnertubeEndpoint.Video> popular = new java.util.ArrayList<InnertubeEndpoint.Video>();
        String popularAvatar = POPULAR_AVATAR;
        /** Newest uploads of the channel that uploaded last: the first shelf of Home. */
        List<InnertubeEndpoint.Video> firstChannelVideos = new java.util.ArrayList<InnertubeEndpoint.Video>();
    }

    /** YouTube's auto-generated "#PopularOnYouTube" channel. */
    static final String POPULAR_CHANNEL = "UCF0pVplsI8R5kcAqgtoRqoA";
    /** That channel's picture, still on YouTube's image servers though the channel is gone. */
    private static final String POPULAR_AVATAR = "https://yt3.ggpht.com/"
            + "1iSJqBRmL9FGwCqisL_l8xWGV82F5z4j9oqbcGD1qQmmWXTlNtsiWBlSuIaBx7w4pzAtvLZhzMBjf4m0ew=s176-nd";

    static byte[] home(int clientMajorVersion, List<InnertubeEndpoint.Video> home,
                       List<InnertubeEndpoint.Video> second, long now,
                       java.util.Map<String, String> avatars, boolean signedIn, HomeExtras extras) {
        List<InnertubeEndpoint.Video> channelVideos = extras.subscriptionVideos;
        boolean v11Tabs = clientMajorVersion >= 11;
        VideoListProto.Root root = browseRoot();
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer();
        if (clientMajorVersion >= PIVOT_BAR_VERSION) {
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs homeTab =
                    tab("FEwhat_to_watch", "Home", true, 0, isClient143853()
                            ? homeTopics(extras) : videoSections(home, now, true, avatars));
            if (isClient143853()) {
                VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                        .ContentEntry.ContentData.ContentActualData feed = homeVideoSections(home, now, avatars, extras.posts);
                if (home.isEmpty() && !extras.selectedTopic.isEmpty()) {
                    feed.addSection(new VideoListProto.ItemSectionRenderer().addIcsContent(
                            new VideoListProto.ItemSectionRenderer.IcsContents().addMessage(
                                    new VideoListProto.MessageRenderer().setText(browseRuns(tr("No videos found"))))));
                }
                if (extras.showHomeShortcuts) {
                    homeTab.getTabRender(0).getContentsEntry(0).getContentArray(0)
                            .addC(homeShortcuts());
                }
                homeTab.getTabRender(0).getContentsEntry(0).getContentArray(0).addC(feed);
            }
            tabs.addTab(homeTab);
            return finishBrowse(root, tabs, null);
        }
        if (!v11Tabs) {
            // 10.x: icon tabs like the 2015 redesign - Home (shelves), Subscriptions (or
            // Trending when signed out) and Account.
            tabs.addTab(homeShelves(home, now, avatars, 65, signedIn, extras));
            if (signedIn && !channelVideos.isEmpty()) {
                VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs subscriptions =
                        tab("FEsubscriptions", "Subscriptions", false, 66, videoSections(channelVideos, now));
                if (!extras.channels.isEmpty()) {
                    subscriptions.getTabRender(0).getContentsEntry(0).getContentArray(0)
                            .setSubMenu(channelBar(extras.channels));
                }
                tabs.addTab(subscriptions);
            } else {
                tabs.addTab(tab("FEtrending", "Trending", false, 67, videoSections(home, now)));
            }
            tabs.addTab(accountTab(signedIn, extras));
            return finishBrowse(root, tabs, textHeader("YouTube"));
        }
        tabs.addTab(tab("FEwhat_to_watch", "Home", true, 65, videoSections(home, now)));
        tabs.addTab(tab("FEtrending", "Trending", false, 67, videoSections(second, now)));
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData account = tabContent();
        account.addSection(new VideoListProto.ItemSectionRenderer().addIcsContent(
                new VideoListProto.ItemSectionRenderer.IcsContents().addAccountLink(
                        new VideoListProto.AccountTabLink()
                                .setIconData(new VideoListProto.AccountTabLink.Icon().setIconType(69))
                                .addText(browseRuns("Account")))));
        tabs.addTab(tab("FEaccount", "Account", false, 69, account));
        return finishBrowse(root, tabs, textHeader("YouTube"));
    }

    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData homeVideoSections(
                    List<InnertubeEndpoint.Video> videos, long now, java.util.Map<String, String> avatars,
                    List<ChannelEndpoint.Post> posts) {
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData videoContent = videoSections(videos, now, true, avatars);
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData content = tabContent();
        int nextPost = 0;
        for (int i = 0; i < videoContent.getSectionCount(); i++) {
            content.addSection(videoContent.getSection(i));
            if ((i + 1) % 3 == 0 && nextPost < posts.size()) {
                content.addSection(new VideoListProto.ItemSectionRenderer().addIcsContent(
                        new VideoListProto.ItemSectionRenderer.IcsContents().addPost(communityPost(posts.get(nextPost++)))));
            }
        }
        return content;
    }

    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData homeTopics(HomeExtras extras) {
        com.viitube.proxy.proto.ProtoWriter cloud = new com.viitube.proxy.proto.ProtoWriter();
        cloud.writeBytes(1, homeTopicChip(tr("All"), "", extras.selectedTopic.isEmpty()));
        for (String topic : extras.topics) {
            cloud.writeBytes(1, homeTopicChip(tr(topic), topic, topic.equals(extras.selectedTopic)));
        }
        cloud.writeBool(5, true);
        return tabContent().setChipCloud(cloud.toByteArray());
    }

    private static byte[] homeTopicChip(String label, String topic, boolean selected) {
        com.viitube.proxy.proto.ProtoWriter style = new com.viitube.proxy.proto.ProtoWriter();
        style.writeInt32(1, 6);
        com.viitube.proxy.proto.ProtoWriter chip = new com.viitube.proxy.proto.ProtoWriter();
        chip.writeBytes(1, style.toByteArray());
        chip.writeMessage(2, browseRuns(label));
        chip.writeMessage(3, browseNavigation("FEwhat_to_watch",
                topic.isEmpty() ? null : HOME_TOPIC_PARAMS + topic, null));
        chip.writeBool(9, selected);
        return rawField(91394224, chip.toByteArray());
    }

    static final String HOME_TOPIC_PARAMS = "vtphome:";

    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData homeShortcuts() {
        String musicUrl = "https://music.youtube.com/";
        VideoListProto.BrowseNavigation fallback = new VideoListProto.BrowseNavigation().setUrl(
                new VideoListProto.BrowseNavigation.UrlData().setUrl(musicUrl));
        com.viitube.proxy.proto.ProtoWriter deepLink = new com.viitube.proxy.proto.ProtoWriter();
        deepLink.writeString(1, "com.google.android.apps.youtube.music");
        deepLink.writeString(2, musicUrl);
        deepLink.writeMessage(4, fallback);
        com.viitube.proxy.proto.ProtoWriter buttons = new com.viitube.proxy.proto.ProtoWriter();
        buttons.writeBytes(1, homeShortcutButton(tr("Music app"), 448,
                new VideoListProto.BrowseNavigation().setAppDeepLink(deepLink.toByteArray())));
        String originalsId = "UCqVDpXKLmKeBU_yyt_QkItQ";
        buttons.writeBytes(1, homeShortcutButton("Originals", 401,
                browseNavigation(originalsId, null, "/channel/" + originalsId)));
        com.viitube.proxy.proto.ProtoWriter separator = new com.viitube.proxy.proto.ProtoWriter();
        separator.writeBool(1, true);
        separator.writeFixed32(2, Float.floatToIntBits(0f));
        return tabContent().addSection(new VideoListProto.ItemSectionRenderer()
                .addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                        .setHorizontalButtons(buttons.toByteArray()))
                .setSeparator(separator.toByteArray()));
    }

    private static byte[] homeShortcutButton(String label, int icon, VideoListProto.BrowseNavigation navigation) {
        com.viitube.proxy.proto.ProtoWriter button = new com.viitube.proxy.proto.ProtoWriter();
        // Style 17 preserves the branded drawable colors and uses native text and ripple colors.
        button.writeInt32(1, 17);
        button.writeMessage(5, browseRuns(label));
        button.writeBytes(8, iconBytes(icon));
        button.writeMessage(9, navigation);
        return rawField(65153809, button.toByteArray());
    }

    static byte[] homeWithInboxBadge(byte[] home, int clientMajorVersion, boolean signedIn) {
        if (clientMajorVersion < 14 || !signedIn) return home;
        // updateBrowseTabNewContentAction: target, count, and timestamp.
        com.viitube.proxy.proto.ProtoWriter update = new com.viitube.proxy.proto.ProtoWriter();
        update.writeString(1, "FEshared");
        update.writeInt64(4, 5);
        update.writeInt32(5, (int) (System.currentTimeMillis() / 1000));
        com.viitube.proxy.proto.ProtoWriter command = new com.viitube.proxy.proto.ProtoWriter();
        command.writeBytes(29, rawField(102200546, update.toByteArray()));
        byte[] badge = command.toByteArray();
        byte[] response = java.util.Arrays.copyOf(home, home.length + badge.length);
        System.arraycopy(badge, 0, response, home.length, badge.length);
        return response;
    }

    /**
     * The 10.x Account tab, as the 2015 one: History, My videos, Watch
     * later and Liked videos, then the account's playlists A-Z with their thumbnails.
     */
    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs accountTab(
            boolean signedIn, HomeExtras extras) {
        List<VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData> parts =
                new java.util.ArrayList<VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer
                        .Tabs.TabRenderer.ContentEntry.ContentData.ContentActualData>();
        VideoListProto.ItemSectionRenderer links = new VideoListProto.ItemSectionRenderer();
        links.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents().addAccountLink(
                browseLink(tr("History"), 2, "FEhistory")));
        if (signedIn) {
            if (!extras.ownChannel.isEmpty()) {
                links.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents().addAccountLink(
                        browseLink(tr("My videos"), 10, extras.ownChannel)));
            }
            links.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents().addAccountLink(
                    new VideoListProto.AccountTabLink()
                            .setImage(browseThumbnails(BELL_ICON_URL, 48, 48))
                            .addText(browseRuns(tr("Notifications")))
                            .setNavigation(browseNavigation("FEnotifications_inbox", null, null))));
            links.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents().addAccountLink(
                    browseLink(tr("Watch later"), ICON_WATCH_LATER, "VLWL")));
        }
        parts.add(tabContent().addSection(links));
        List<String[]> sorted = new java.util.ArrayList<String[]>();
        for (String[] playlist : extras.playlists) {
            if (!playlist[0].equals("WL") && !playlist[0].equals("LL")) sorted.add(playlist);
        }
        java.util.Collections.sort(sorted, new java.util.Comparator<String[]>() {
            @Override
            public int compare(String[] a, String[] b) {
                return a[1].compareToIgnoreCase(b[1]);
            }
        });
        if (signedIn && !sorted.isEmpty()) {
            VideoListProto.ItemSectionRenderer playlists = new VideoListProto.ItemSectionRenderer();
            playlists.setHeader(new com.viitube.proxy.proto.SortMenuProto.TitleHeader(
                    tr("Playlists") + " (A-Z)"));
            for (String[] playlist : sorted) {
                // Rows of a square thumbnail and the title, the count after it in grey: the
                // compact link of 10.x has one line only.
                String thumb = playlist[3].isEmpty() ? DEFAULT_PLAYLIST_THUMB : playlist[3];
                String count = playlist[2].isEmpty() ? "" : videoCount(playlist[2]);
                com.viitube.proxy.proto.ProtoWriter title = new com.viitube.proxy.proto.ProtoWriter();
                com.viitube.proxy.proto.ProtoWriter name = new com.viitube.proxy.proto.ProtoWriter();
                name.writeString(1, playlist[1]);
                title.writeBytes(1, name.toByteArray());
                if (!count.isEmpty()) {
                    com.viitube.proxy.proto.ProtoWriter grey = new com.viitube.proxy.proto.ProtoWriter();
                    grey.writeString(1, "  \u00b7  " + count);
                    grey.writeUInt32(8, 0xFF909090);
                    title.writeBytes(1, grey.toByteArray());
                }
                playlists.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents().addAccountLink(
                        new VideoListProto.AccountTabLink()
                                .setImage(browseThumbnails(thumb, 120, 90))
                                .setRawTitle(title.toByteArray())
                                .setNavigation(browseNavigation("VL" + playlist[0], null, null))));
            }
            parts.add(tabContent().addSection(playlists));
        }
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs account =
                tab("FEaccount", "Account", false, 69, parts.get(0));
        if (signedIn && !extras.accountName.isEmpty()) {
            // Tab header 7 (kia) -> activeAccountHeaderRenderer ivd {name 1, photo 2, banner 3}:
            // the banner with the picture and name over it, as in the drawer.
            com.viitube.proxy.proto.ProtoWriter header = new com.viitube.proxy.proto.ProtoWriter();
            header.writeBytes(1, browseRuns(extras.accountName).toByteArray());
            header.writeBytes(2, browseThumbnails(avatarOrDefault(extras.accountPhoto), 240, 240).toByteArray());
            String banner = extras.accountBanner.isEmpty() ? DEFAULT_BANNER_URL : extras.accountBanner;
            header.writeBytes(3, browseThumbnails(banner, 1060, 175).toByteArray());
            if (!extras.ownChannel.isEmpty()) {
                header.writeBytes(4, browseNavigation(extras.ownChannel, null, null).toByteArray());
            }
            com.viitube.proxy.proto.ProtoWriter tabHeader = new com.viitube.proxy.proto.ProtoWriter();
            tabHeader.writeBytes(7, rawField(ACCOUNT_HEADER, header.toByteArray()));
            account.getTabRender(0).setRaw(tabHeader.toByteArray());
        }
        for (int i = 1; i < parts.size(); i++) {
            account.getTabRender(0).getContentsEntry(0).getContentArray(0).addC(parts.get(i));
        }
        return account;
    }

    /** Videos a home shelf shows before its "more" arrow (the app's default too). */
    private static final int SHELF_COLLAPSED = 3;
    private static final int SHELF_MAX = 9;
    private static final int SHELF_MIXED = 6;
    private static final int SHELF_CHANNELS = 8;
    /** Legacy shelf content (51431404 -> job {items = 1}). */
    private static final int VERTICAL_LIST = 51431404;
    /** The video entry of a 10.x vertical list (jod 60373625 -> jmy); it takes no compactVideo. */
    private static final int SHELF_VIDEO = 60373625;

    /**
     * jmy, as cme binds it: videoId 1, thumbnail 2, title 3, details 5 (views and age), length
     * 7, navigation 8, author 10.
     */
    private static byte[] shelfVideo(InnertubeEndpoint.Video video, long now, boolean showDetails) {
        com.viitube.proxy.proto.ProtoWriter item = new com.viitube.proxy.proto.ProtoWriter();
        item.writeString(1, video.id);
        item.writeBytes(2, browseThumbnails(hqThumbnail(video.id), 480, 360).toByteArray());
        item.writeBytes(3, browseRuns(video.title).toByteArray());
        if (showDetails) {
            long views = parseCount(video.views);
            String details = shortCount(views, "views");
            String age = relativeTime(video.published, now);
            if (!age.isEmpty()) details = details.isEmpty() ? age : details + " \u00b7 " + age;
            item.writeBytes(5, browseRuns(details).toByteArray());
        }
        String length = lengthText(video.duration);
        if (!length.isEmpty()) item.writeBytes(7, browseRuns(length).toByteArray());
        item.writeBytes(8, new VideoListProto.NavigationData().setNavProperties(
                new VideoListProto.NavigationData.NavData().setNavId(video.id)).toByteArray());
        item.writeBytes(10, browseRuns(video.channel).toByteArray());
        byte[] menu = videoMenu(video.id, video.title);
        if (menu != null) item.writeBytes(24, menu);                              // ⋮ (jtz)
        return item.toByteArray();
    }

    /**
     * The Home tab of 10.x and 11.x: shelves, as those apps showed it. A channel with more
     * than one video in the feed gets a shelf of its own under its name and avatar; the
     * other videos are gathered into shelves of their own between them. Every shelf is an
     * entry of the list by itself, because the app reads one renderer per entry.
     */
    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs homeShelves(
            List<InnertubeEndpoint.Video> videos, long now, java.util.Map<String, String> avatars,
            int icon, boolean signedIn, HomeExtras extras) {
        List<InnertubeEndpoint.Video> channelVideos = extras.subscriptionVideos;
        // Channel shelves: the subscribed channels, newest upload first as the feed lists them.
        java.util.Map<String, List<InnertubeEndpoint.Video>> byChannel =
                new java.util.LinkedHashMap<String, List<InnertubeEndpoint.Video>>();
        for (InnertubeEndpoint.Video video : channelVideos.isEmpty() ? videos : channelVideos) {
            if (video.channelId == null || video.channelId.isEmpty()) continue;
            List<InnertubeEndpoint.Video> list = byChannel.get(video.channelId);
            if (list == null) byChannel.put(video.channelId, list = new java.util.ArrayList<InnertubeEndpoint.Video>());
            list.add(video);
        }
        List<VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData> channelParts =
                new java.util.ArrayList<VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer
                        .Tabs.TabRenderer.ContentEntry.ContentData.ContentActualData>();
        java.util.Set<String> shown = new java.util.HashSet<String>();
        boolean first = !channelVideos.isEmpty();
        for (java.util.Map.Entry<String, List<InnertubeEndpoint.Video>> entry : byChannel.entrySet()) {
            List<InnertubeEndpoint.Video> own = entry.getValue();
            if (first && extras.firstChannelVideos.size() > own.size()) own = extras.firstChannelVideos;
            // The channel that uploaded last always opens Home; the others need two videos.
            if ((!first && own.size() < 2) || channelParts.size() >= SHELF_CHANNELS) continue;
            first = false;
            String avatar = avatars.get(entry.getKey());
            if (avatar == null || avatar.isEmpty()) avatar = own.get(0).channelAvatar;
            channelParts.add(shelfPart(own.get(0).channel, null, avatarOrDefault(avatar), entry.getKey(), own, now));
            for (int i = 0; i < own.size() && i < SHELF_MAX; i++) shown.add(own.get(i).id);
        }
        // Second: the chart under the #PopularOnYouTube channel, as a recommended channel.
        List<InnertubeEndpoint.Video> chart = new java.util.ArrayList<InnertubeEndpoint.Video>();
        for (InnertubeEndpoint.Video video : extras.popular.isEmpty() ? videos : extras.popular) {
            if (chart.size() == SHELF_MAX) break;
            if (shown.add(video.id)) chart.add(video);
        }
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData popularPart = chart.isEmpty() ? null
                : shelfPart("#PopularOnYouTube", tr("Recommended channel for you"),
                        avatarOrDefault(extras.popularAvatar), POPULAR_CHANNEL, chart, now);
        // The rest of the feed, in shelves of its own between the channels.
        String mixedTitle = tr(signedIn ? "Recommended" : "Popular on YouTube");
        List<VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData> mixedParts =
                new java.util.ArrayList<VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer
                        .Tabs.TabRenderer.ContentEntry.ContentData.ContentActualData>();
        List<InnertubeEndpoint.Video> mixed = new java.util.ArrayList<InnertubeEndpoint.Video>();
        for (InnertubeEndpoint.Video video : videos) {
            if (shown.contains(video.id)) continue;
            mixed.add(video);
            if (mixed.size() == SHELF_MIXED) {
                mixedParts.add(shelfPart(mixedTitle, null, null, null, mixed, now));
                mixed = new java.util.ArrayList<InnertubeEndpoint.Video>();
            }
        }
        if (!mixed.isEmpty()) mixedParts.add(shelfPart(mixedTitle, null, null, null, mixed, now));
        List<VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData> parts =
                new java.util.ArrayList<VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer
                        .Tabs.TabRenderer.ContentEntry.ContentData.ContentActualData>();
        if (!channelParts.isEmpty() && !channelVideos.isEmpty()) parts.add(channelParts.remove(0));
        if (popularPart != null) parts.add(popularPart);
        for (int i = 0; i < Math.max(channelParts.size(), mixedParts.size()); i++) {
            if (i < mixedParts.size()) parts.add(mixedParts.get(i));
            if (i < channelParts.size()) parts.add(channelParts.get(i));
        }
        if (parts.isEmpty()) return tab("FEwhat_to_watch", "Home", true, icon, videoSections(videos, now));
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs homeTab =
                tab("FEwhat_to_watch", "Home", true, icon, parts.get(0));
        for (int i = 1; i < parts.size(); i++) {
            homeTab.getTabRender(0).getContentsEntry(0).getContentArray(0).addC(parts.get(i));
        }
        return homeTab;
    }

    /**
     * One 10.x/11.x shelf (kfq): title 1, avatar 2 (Thumbnails), content 5 = a vertical list
     * of compact videos that shows three of them until it is expanded, endpoint 17 (the channel).
     */
    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData shelfPart(String title, String subtitle,
                                                                  String avatar,
                                                                  String channelId,
                                                                  List<InnertubeEndpoint.Video> videos,
                                                                  long now) {
        return shelfPart(title, subtitle, avatar, channelId, videos, now, true, true);
    }

    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData shelfPart(String title, String subtitle,
                                                                  String avatar, String channelId,
                                                                  List<InnertubeEndpoint.Video> videos,
                                                                  long now, boolean collapsed,
                                                                  boolean showDetails) {
        com.viitube.proxy.proto.ProtoWriter list = new com.viitube.proxy.proto.ProtoWriter();
        for (int i = 0; i < videos.size() && i < SHELF_MAX; i++) {
            list.writeBytes(1, rawField(SHELF_VIDEO, shelfVideo(videos.get(i), now, showDetails)));
        }
        if (collapsed) list.writeUInt32(6, SHELF_COLLAPSED);
        com.viitube.proxy.proto.ProtoWriter raw = new com.viitube.proxy.proto.ProtoWriter();
        if (avatar != null) raw.writeBytes(2, browseThumbnails(avatar, 88, 88).toByteArray());
        if (subtitle != null) raw.writeBytes(12, browseRuns(subtitle).toByteArray());
        raw.writeBytes(5, rawField(VERTICAL_LIST, list.toByteArray()));
        if (channelId != null) raw.writeBytes(17, browseNavigation(channelId, null, null).toByteArray());
        VideoListProto.ShelfRenderer shelf = new VideoListProto.ShelfRenderer()
                .setHeader(new VideoListProto.ShelfRenderer.ShelfHeader().addContent(
                        new VideoListProto.ShelfRenderer.ShelfHeader.Contents().setShelfName(title)))
                .setRaw(raw.toByteArray());
        return tabContent().addShelf(shelf);
    }

    private static VideoListProto.AccountTabLink browseLink(String text, int icon, String browseId) {
        VideoListProto.AccountTabLink link = new VideoListProto.AccountTabLink()
                .setIconData(new VideoListProto.AccountTabLink.Icon().setIconType(icon))
                .addText(browseRuns(text));
        if (browseId != null) link.setNavigation(browseNavigation(browseId, null, null));
        return link;
    }

    /** One tab of link rows, as the Library and Account pages of the bottom bar are built. */
    private static byte[] linkPage(String identifier, String title,
                                   List<VideoListProto.AccountTabLink> links) {
        VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer();
        for (VideoListProto.AccountTabLink link : links) {
            section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents().addAccountLink(link));
        }
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData content = tabContent();
        content.addSection(section);
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer()
                        .addTab(tab(identifier, title, true, 0, content));
        return finishBrowse(browseRoot(), tabs, textHeader(title));
    }

    // Icons of the Library rows (IconType numbers from the app's icon table, gsu).
    /** The blue "+" the proxy draws (IconEndpoint): the app's own "+" icons are white. */
    private static final String ADD_ICON_URL = "http://127.0.0.1:8080/proxy/icon/add.png";
    private static final int ICON_WATCH_LATER = 3;
    /** The bell of the 2015 Account tab: 10.18 has only a speech bubble for notifications. */
    private static final String BELL_ICON_URL =
            "https://www.gstatic.com/images/icons/material/system/2x/notifications_grey600_24dp.png";
    /** YouTube's default channel art, the grey triangles the drawer shows too. */
    private static final String DEFAULT_BANNER_URL =
            "https://s.ytimg.com/yts/img/channels/c4/default_banner-vfl7DRgTn.png";
    /** activeAccountHeaderRenderer, the extension of the 10.x tab header (kia). */
    private static final int ACCOUNT_HEADER = 77195710;
    private static final int ICON_LIKES_PLAYLIST = 16;
    /** NavigationEndpoint field of createPlaylistServiceEndpoint (acmx): opens the app's dialog. */
    private static final int CREATE_PLAYLIST_ENDPOINT = 85650004;

    /** FormattedString addp {runs = 1 {text = 1, textColor = 8 (ARGB)}}. */
    private static byte[] coloredText(String text, int argb) {
        com.viitube.proxy.proto.ProtoWriter run = new com.viitube.proxy.proto.ProtoWriter();  // afmq
        run.writeString(1, text);
        run.writeUInt32(8, argb);
        com.viitube.proxy.proto.ProtoWriter string = new com.viitube.proxy.proto.ProtoWriter();
        string.writeBytes(1, run.toByteArray());
        return string.toByteArray();
    }

    /** One Library row: {id, title, count, thumbnail}, with an icon or else the thumbnail. */
    private static VideoListProto.ItemSectionRenderer.IcsContents libraryRow(String[] playlist,
                                                                           String title, int icon) {
        if (useModernFeedLayout()) {
            com.viitube.proxy.proto.ProtoWriter image = new com.viitube.proxy.proto.ProtoWriter();
            if (icon != 0) {
                image.writeBytes(94583035, rawField(1, iconBytes(icon)));
            } else {
                String url = playlist[3].isEmpty() ? DEFAULT_PLAYLIST_THUMB : playlist[3];
                image.writeBytes(72426385, rawField(1, browseThumbnails(url, 120, 90).toByteArray()));
            }
            return libraryCompactRow(title, videoCount(playlist[2]), image.toByteArray(), "VL" + playlist[0]);
        }
        VideoListProto.AccountTabLink link = new VideoListProto.AccountTabLink()
                .addText(browseRuns(title))
                .setSubtitle(browseRuns(videoCount(playlist[2])))
                .setNavigation(browseNavigation("VL" + playlist[0], null, null));
        if (icon != 0) {
            link.setIconData(new VideoListProto.AccountTabLink.Icon().setIconType(icon));
        } else {
            link.setImage(browseThumbnails(playlist[3].isEmpty() ? DEFAULT_PLAYLIST_THUMB : playlist[3],
                    120, 90));
        }
        return new VideoListProto.ItemSectionRenderer.IcsContents().addAccountLink(link);
    }

    private static VideoListProto.ItemSectionRenderer.IcsContents libraryCompactRow(
            String title, String subtitle, byte[] image, String browseId) {
        com.viitube.proxy.proto.ProtoWriter row = new com.viitube.proxy.proto.ProtoWriter();
        row.writeMessage(1, browseRuns(title));
        if (subtitle != null) row.writeMessage(2, browseRuns(subtitle));
        row.writeBytes(3, image);
        if (browseId != null) row.writeMessage(4, browseNavigation(browseId, null, null));
        return new VideoListProto.ItemSectionRenderer.IcsContents().setCompactList(row.toByteArray());
    }

    /** A slim native row (icon, title, optional grey subtitle), as the 10.x Account links are. */
    private static VideoListProto.ItemSectionRenderer.IcsContents libraryShortcut(
            String title, int icon, String browseId, String subtitle) {
        if (isClient143853() && subtitle != null) {
            byte[] image = rawField(94583035, rawField(1, iconBytes(icon)));
            return libraryCompactRow(tr(title), subtitle, image, browseId);
        }
        VideoListProto.AccountTabLink link = browseLink(tr(title), icon, browseId);
        if (subtitle != null) link.setSubtitle(browseRuns(subtitle));
        return new VideoListProto.ItemSectionRenderer.IcsContents().addAccountLink(link);
    }

    /** "2 unwatched videos", the Watch later row's count. */
    static String unwatchedCount(String count) {
        String digits = count.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return videoCount(count);
        if (isPolish()) {
            String videos = videoCount(count);
            if (digits.matches("0+")) return "Brak nieobejrzanych filmów";
            if (digits.matches("0*1")) return "1 nieobejrzany film";
            return videos.replace(" filmy", " nieobejrzane filmy")
                    .replace(" filmów", " nieobejrzanych filmów");
        }
        if (digits.matches("0+")) return "No unwatched videos";
        return videoCount(count).replace(" video", " unwatched video");
    }

    private static final String DEFAULT_PLAYLIST_THUMB = "https://i.ytimg.com/img/no_thumbnail.jpg";

    /** "12 videos", "No videos"; Polish with its plural forms. */
    static String videoCount(String count) {
        String digits = count.replaceAll("[^0-9]", "");
        if (digits.isEmpty() || digits.equals("0")) return isPolish() ? "Brak filmów" : "No videos";
        long n;
        try {
            n = Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return count;
        }
        String number = String.format(Locale.US, "%,d", n);
        if (!isPolish()) return number + (n == 1 ? " video" : " videos");
        number = number.replace(',', ' ');
        if (n == 1) return "1 film";
        long tens = n % 100;
        long ones = n % 10;
        if (ones >= 2 && ones <= 4 && (tens < 12 || tens > 14)) return number + " filmy";
        return number + " filmów";
    }

    /** Library shortcuts and playlists; older clients keep Watch later among their playlists. */
    static byte[] library(List<String[]> playlists, boolean signedIn, String ownChannel,
                          List<InnertubeEndpoint.Video> history, long now) {
        return library(playlists, signedIn, ownChannel, history, now, 0);
    }

    /** {@code sort}: 0 recently added, 1 A-Z (the Playlists header's menu). */
    static byte[] library(List<String[]> playlists, boolean signedIn, String ownChannel,
                          List<InnertubeEndpoint.Video> history, long now, int sort) {
        boolean shortcuts = signedIn && useModernFeedLayout();
        boolean recent = shortcuts && !history.isEmpty();
        if (playlists.isEmpty() && !shortcuts) return library();
        String[] watchLater = null;
        String[] liked = null;
        for (String[] playlist : playlists) {
            if (playlist[0].equals("WL")) watchLater = playlist;
            else if (playlist[0].equals("LL")) liked = playlist;
        }
        VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer();
        if (shortcuts) {
            String[] labels = {tr("Recently added"), tr("A-Z")};
            com.viitube.proxy.proto.ProtoMessage[] endpoints = new com.viitube.proxy.proto.ProtoMessage[2];
            for (int i = 0; i < 2; i++) endpoints[i] = browseNavigation("FElibrary", SORT_PARAMS + i, null);
            int selected = sort == 1 ? 1 : 0;
            com.viitube.proxy.proto.SortMenuProto menu = new com.viitube.proxy.proto.SortMenuProto(
                    labels[selected], labels, endpoints, selected).withoutIcon();
            section.setHeader(isClient143853() ? menu.titleMenuHeader(tr("Playlists"))
                    : menu.header(tr("Playlists")));
        } else {
            section.setHeader(new com.viitube.proxy.proto.SortMenuProto.TitleHeader(tr("Playlists")));
        }
        com.viitube.proxy.proto.ProtoWriter create = new com.viitube.proxy.proto.ProtoWriter(); // acdz
        create.writeBytes(CREATE_PLAYLIST_ENDPOINT, new byte[0]);
        section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents().addAccountLink(
                new VideoListProto.AccountTabLink()
                        .setImage(browseThumbnails(ADD_ICON_URL, 96, 96))
                        .setRawTitle(coloredText(tr("New playlist"), IconEndpoint.BLUE))
                        .setRawNavigation(create.toByteArray())));
        if (watchLater != null && !shortcuts)
            section.addIcsContent(libraryRow(watchLater, tr("Watch later"), ICON_WATCH_LATER));
        List<String[]> others = new java.util.ArrayList<String[]>();
        for (String[] playlist : playlists) {
            if (playlist != watchLater && playlist != liked) others.add(playlist);
        }
        if (sort == 1) {
            if (liked != null) others.add(liked);
            final String[] likedPlaylist = liked;
            java.util.Collections.sort(others, new java.util.Comparator<String[]>() {
                @Override
                public int compare(String[] a, String[] b) {
                    String left = a == likedPlaylist ? tr("Liked videos") : a[1];
                    String right = b == likedPlaylist ? tr("Liked videos") : b[1];
                    return left.compareToIgnoreCase(right);
                }
            });
        } else if (liked != null) {
            others.add(0, liked);
        }
        for (String[] playlist : others) {
            section.addIcsContent(playlist == liked
                    ? libraryRow(playlist, tr("Liked videos"), ICON_LIKES_PLAYLIST)
                    : libraryRow(playlist, playlist[1], 0));
        }
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData content = tabContent();
        if (shortcuts) {
            VideoListProto.ItemSectionRenderer links = new VideoListProto.ItemSectionRenderer();
            links.addIcsContent(libraryShortcut("History", 2, "FEhistory", null));
            links.addIcsContent(libraryShortcut("Downloads", ICON_DOWNLOAD, null, tr("20 recommendations")));
            links.addIcsContent(libraryShortcut("My videos", 658,
                    ownChannel.isEmpty() ? null : ownChannel, null));
            links.addIcsContent(libraryShortcut("Purchases", 4, null, null));
            String count = watchLater == null || watchLater[2].isEmpty() ? null : unwatchedCount(watchLater[2]);
            links.addIcsContent(libraryShortcut("Watch later", ICON_WATCH_LATER, "VLWL", count));
            content.addSection(links);
        }
        if (!shortcuts) content.addSection(section);
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs libraryTab =
                tab("FElibrary", tr("Library"), true, 0, recent
                        ? (isClient143853() ? libraryRecent(history, now)
                        : shelfPart(tr("Recent"), null, null, null, history, now, false, false)) : content);
        if (recent) {
            libraryTab.getTabRender(0).getContentsEntry(0).getContentArray(0).addC(content);
        }
        if (shortcuts) {
            libraryTab.getTabRender(0).getContentsEntry(0).getContentArray(0)
                    .addC(tabContent().addSection(section));
        }
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer()
                        .addTab(libraryTab);
        return finishBrowse(browseRoot(), tabs, textHeader(tr("Library")));
    }

    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData libraryRecent(List<InnertubeEndpoint.Video> videos,
                                                                       long now) {
        com.viitube.proxy.proto.ProtoWriter list = new com.viitube.proxy.proto.ProtoWriter();
        for (int i = 0; i < videos.size() && i < SHELF_MAX; i++) {
            InnertubeEndpoint.Video video = videos.get(i);
            list.writeBytes(1, rawField(120168182, creatorShelfVideo(video, video.channel, now, false)));
        }
        com.viitube.proxy.proto.ProtoWriter header = new com.viitube.proxy.proto.ProtoWriter();
        header.writeMessage(1, browseRuns(tr("Recent")));
        list.writeBytes(4, rawField(120280839, header.toByteArray()));
        com.viitube.proxy.proto.ProtoWriter separator = new com.viitube.proxy.proto.ProtoWriter();
        separator.writeBool(1, true);
        separator.writeFixed32(2, Float.floatToIntBits(8f));
        return tabContent().addSection(new VideoListProto.ItemSectionRenderer()
                .addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                        .setHorizontalCards(list.toByteArray()))
                .setSeparator(separator.toByteArray()));
    }

    /**
     * FElibrary, the third item of the bottom bar. Watch history, Watch later and playlists need
     * an account, so the page links to the feeds this proxy does serve.
     */
    static byte[] library() {
        List<VideoListProto.AccountTabLink> links = new java.util.ArrayList<VideoListProto.AccountTabLink>();
        links.add(browseLink("Popular on YouTube", ICON_TAB_TRENDING, "FEtrending"));
        links.add(browseLink("Music", ICON_MIX, "FEmusic"));
        return linkPage("FElibrary", "Library", links);
    }

    /** The native signed-out subscriptions zero-state promo. */
    private static byte[] subscriptionsPromo() {
        com.viitube.proxy.proto.ProtoWriter colors = new com.viitube.proxy.proto.ProtoWriter();
        colors.writeUInt32(1, 0xff065fd4);
        colors.writeUInt32(2, 0xffffffff);
        com.viitube.proxy.proto.ProtoWriter button = new com.viitube.proxy.proto.ProtoWriter();
        button.writeBytes(17, rawField(118483990, colors.toByteArray()));
        button.writeBytes(5, formattedBytes(tr("SIGN IN")));
        button.writeBytes(9, rawField(49706687, new byte[0]));
        com.viitube.proxy.proto.ProtoWriter promo = new com.viitube.proxy.proto.ProtoWriter();
        promo.writeBytes(1, formattedBytes(tr("Don't miss new videos")));
        promo.writeBytes(2, formattedBytes(tr("Sign in to see updates from your favourite YouTube channels")));
        if (isClient143853()) {
            promo.writeMessage(7, browseThumbnails("http://127.0.0.1:8080/proxy/icon/subscriptions-original-2019.png", 200, 200));
        } else {
            promo.writeMessage(7, browseThumbnails("http://127.0.0.1:8080/proxy/icon/subscriptions-2019.png", 200, 200));
        }
        promo.writeBytes(8, rawField(65153809, button.toByteArray()));
        return promo.toByteArray();
    }

    static byte[] subscriptions(boolean signedIn) {
        if (!signedIn && useModernFeedLayout()) {
            VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer()
                    .addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                            .setBackgroundPromo(subscriptionsPromo()));
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                    .ContentEntry.ContentData.ContentActualData content = tabContent();
            content.addSection(section);
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs =
                    new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer()
                            .addTab(tab("FEsubscriptions", tr("Subscriptions"), true, 0, content));
            return finishBrowse(browseRoot(), tabs, textHeader(tr("Subscriptions")));
        }
        List<VideoListProto.AccountTabLink> links = new java.util.ArrayList<VideoListProto.AccountTabLink>();
        links.add(browseLink(tr(signedIn ? "No subscription videos available."
                        : "Sign in to see updates from your favourite YouTube channels"),
                ICON_PIVOT_SUBSCRIPTIONS, null));
        links.add(browseLink("Popular on YouTube", ICON_TAB_TRENDING, "FEtrending"));
        links.add(browseLink("Music", ICON_MIX, "FEmusic"));
        return linkPage("FEsubscriptions", "Subscriptions", links);
    }

    static byte[] notificationsSignIn() {
        List<VideoListProto.AccountTabLink> links = new java.util.ArrayList<VideoListProto.AccountTabLink>();
        links.add(browseLink(tr("Sign in to see notifications"), ICON_TAB_ACCOUNT, null));
        return linkPage("FEnotifications_inbox", tr("Notifications"), links);
    }

    private static byte[] inboxPromo() {
        com.viitube.proxy.proto.ProtoWriter promo = new com.viitube.proxy.proto.ProtoWriter();
        promo.writeBytes(2, formattedBytes(tr("Your shared videos will show up here.")));
        // NO_CONVERSATIONS is the client's built-in empty-inbox illustration.
        promo.writeBytes(3, iconBytes(188));
        return promo.toByteArray();
    }

    private static VideoListProto.ItemSectionRenderer notificationSection(
            List<InnertubeEndpoint.Notification> notifications, String emptyMessage) {
        VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer();
        for (InnertubeEndpoint.Notification notification : notifications) {
            com.viitube.proxy.proto.ProtoWriter item = new com.viitube.proxy.proto.ProtoWriter();
            if (!notification.avatar.isEmpty())
                item.writeMessage(1, browseThumbnails(notification.avatar, 88, 88));
            String thumbnail = notification.thumbnail;
            if (thumbnail.isEmpty() && !notification.videoId.isEmpty())
                thumbnail = hqThumbnail(notification.videoId);
            if (!thumbnail.isEmpty()) item.writeMessage(2, browseThumbnails(thumbnail, 480, 270));
            item.writeMessage(4, browseRuns(notification.message));
            item.writeMessage(5, browseRuns(notification.time));
            NotificationCommentPage commentPage = new NotificationCommentPage(
                    notification.videoId, notification.postParams, notification.commentId);
            if (commentPage.valid()) {
                item.writeMessage(6, browseNavigation(commentPage.browseId(), null, null));
            } else if (!notification.videoId.isEmpty()) {
                item.writeMessage(6, new VideoListProto.NavigationData().setNavProperties(
                        new VideoListProto.NavigationData.NavData().setNavId(notification.videoId)));
            } else if (!notification.browseId.isEmpty()) {
                item.writeMessage(6, browseNavigation(notification.browseId, null, null));
            }
            if (!notification.key.isEmpty()) item.writeString(19, notification.key);
            // Value 1 enables the native local unread indicator; 0 hides it.
            item.writeInt32(28, notification.unread && !notification.key.isEmpty() ? 1 : 0);
            String action = NotificationActions.remember(notification.key);
            if (!action.isEmpty()) item.writeBytes(11, notificationMenu(action));
            section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                    .setNotification(item.toByteArray()));
        }
        if (notifications.isEmpty()) {
            section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                    .addAccountLink(browseLink(tr(emptyMessage), ICON_PIVOT_INBOX, null)));
        }
        return section;
    }

    private static byte[] notificationMenu(String action) {
        com.viitube.proxy.proto.ProtoWriter commands = new com.viitube.proxy.proto.ProtoWriter();
        commands.writeBytes(1, rawField(PERFORM_COMMENT_ACTION, stringField(1, action)));
        commands.writeBytes(1, rawField(77297742, new byte[0]));
        com.viitube.proxy.proto.ProtoWriter hide = new com.viitube.proxy.proto.ProtoWriter();
        hide.writeBytes(1, formattedBytes(tr("Hide")));
        hide.writeBytes(3, rawField(174116574, commands.toByteArray()));
        com.viitube.proxy.proto.ProtoWriter menu = new com.viitube.proxy.proto.ProtoWriter();
        menu.writeBytes(1, rawField(66441108, hide.toByteArray()));
        return rawField(66439850, menu.toByteArray());
    }

    static byte[] inbox(List<InnertubeEndpoint.Notification> items, String emptyMessage) {
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer();
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData messagesContent = tabContent();
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs messagesTab;
        if (isClient143853()) {
            com.viitube.proxy.proto.ProtoWriter separator = new com.viitube.proxy.proto.ProtoWriter();
            separator.writeBool(1, true);
            com.viitube.proxy.proto.ProtoWriter friendsSeparator = new com.viitube.proxy.proto.ProtoWriter();
            friendsSeparator.writeBool(1, true);
            friendsSeparator.writeFixed32(3, Float.floatToIntBits(4f));
            VideoListProto.TextRuns friendsText = new VideoListProto.TextRuns().addRun(
                    new VideoListProto.TextRuns.TextRun()
                            .setText(tr("Friends").toUpperCase(Locale.ROOT))
                            .setBold(1).setColor(0xFF167AC6));
            messagesContent.addSection(new VideoListProto.ItemSectionRenderer()
                    .addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                            .addMessage(new VideoListProto.MessageRenderer()
                                    .setSubtext(friendsText).setHorizontalLayout()))
                    .setSeparator(friendsSeparator.toByteArray()));
            com.viitube.proxy.proto.ProtoWriter button = new com.viitube.proxy.proto.ProtoWriter();
            button.writeInt32(1, 2);
            button.writeBytes(5, formattedBytes(tr("LEARN MORE")));
            button.writeMessage(9, new VideoListProto.BrowseNavigation().setUrl(
                    new VideoListProto.BrowseNavigation.UrlData().setUrl("https://support.google.com/youtube/")));
            VideoListProto.ItemSectionRenderer notice = new VideoListProto.ItemSectionRenderer()
                    .addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                            .addMessage(new VideoListProto.MessageRenderer()
                                    .setText(browseRuns(tr("Messages on YouTube will be going away after 18 September 2019")))
                                    .setButton(rawField(65153809, button.toByteArray()))
                                    .setHorizontalLayout()))
                    .setSeparator(separator.toByteArray());
            com.viitube.proxy.proto.ProtoWriter conversation = new com.viitube.proxy.proto.ProtoWriter();
            conversation.writeMessage(1, browseThumbnails(
                    "http://127.0.0.1:8080/proxy/icon/youtube-profile.jpg", 160, 160));
            conversation.writeMessage(2, browseRuns("YouTube"));
            conversation.writeMessage(6, browseRuns(tr("Introducing a new way to share")));
            conversation.writeMessage(11, browseRuns(tr("2 years ago")));
            conversation.writeString(17, "local-youtube-introduction");
            com.viitube.proxy.proto.ProtoWriter conversationSection = new com.viitube.proxy.proto.ProtoWriter();
            conversationSection.writeBytes(2, rawField(78383206, conversation.toByteArray()));
            VideoListProto.ItemSectionRenderer promo = new VideoListProto.ItemSectionRenderer()
                    .addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                            .setBackgroundPromo(inboxPromo()))
                    .suppressSeparator();
            messagesTab = tab("Messages", tr("Messages"), true, 0, messagesContent);
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry
                    .ContentData sections = messagesTab.getTabRender(0).getContentsEntry(0).getContentArray(0);
            sections.addC(tabContent().addSection(notice));
            sections.addC(tabContent().setConversationSection(conversationSection.toByteArray()));
            sections.addC(tabContent().addSection(promo));
        } else {
            com.viitube.proxy.proto.ProtoWriter learnMore = new com.viitube.proxy.proto.ProtoWriter();
            learnMore.writeBytes(5, formattedBytes(tr("LEARN MORE")));
            VideoListProto.ItemSectionRenderer messages = new VideoListProto.ItemSectionRenderer()
                    .setHeader(new com.viitube.proxy.proto.SortMenuProto.TitleHeader(tr("Friends"), 0xFF167AC6))
                    .addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                            .addMessage(new VideoListProto.MessageRenderer()
                                    .setText(browseRuns(tr("Messages on YouTube will be going away after 18 September 2019")))
                                    .setAction(rawField(65153809, learnMore.toByteArray()))))
                    .addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                            .setBackgroundPromo(inboxPromo()));
            messagesContent.addSection(messages);
            messagesTab = tab("Messages", tr("Messages"), true, 0, messagesContent);
        }
        VideoListProto.ItemSectionRenderer notifications = notificationSection(items, emptyMessage);
        tabs.addTab(messagesTab);
        tabs.addTab(tab("Notifications", tr("Notifications"), false, 0,
                tabContent().addSection(notifications)));
        return finishBrowse(browseRoot(), tabs, null);
    }

    static byte[] notificationList(List<InnertubeEndpoint.Notification> items, String emptyMessage) {
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer().addTab(
                        tab("FEnotifications_inbox", tr("Notifications"), true, 0,
                                tabContent().addSection(notificationSection(items, emptyMessage))));
        return finishBrowse(browseRoot(), tabs, textHeader(tr("Notifications")));
    }

    /** FEaccount. Signing in is not supported. */
    static byte[] account() {
        List<VideoListProto.AccountTabLink> links = new java.util.ArrayList<VideoListProto.AccountTabLink>();
        if (YouTubeAuth.signedIn()) {
            String name = YouTubeAuth.accountName();
            links.add(browseLink(name.isEmpty() ? "Signed in" : name, ICON_TAB_ACCOUNT, null));
            links.add(browseLink("Subscriptions", ICON_PIVOT_SUBSCRIPTIONS, "FEsubscriptions"));
        } else {
            links.add(browseLink("Signing in is not available", ICON_TAB_ACCOUNT, null));
        }
        links.add(browseLink("Popular on YouTube", ICON_TAB_TRENDING, "FEtrending"));
        links.add(browseLink("Music", ICON_MIX, "FEmusic"));
        return linkPage("FEaccount", "Account", links);
    }

    /** A single list of videos (FEtrending, FEmusic). */
    static byte[] videoList(String identifier, String title, List<InnertubeEndpoint.Video> videos,
                            long now) {
        return videoList(identifier, title, videos, now, false, NO_AVATARS);
    }

    /** With {@code feedCards} the videos are the wide cards of the 2017 apps' feeds. */
    static byte[] videoList(String identifier, String title, List<InnertubeEndpoint.Video> videos,
                            long now, boolean feedCards, java.util.Map<String, String> avatars) {
        return videoList(identifier, title, videos, now, feedCards, avatars, null);
    }

    /** The same, with the bar of the account's channels over the list (the Subscriptions feed). */
    static byte[] videoList(String identifier, String title, List<InnertubeEndpoint.Video> videos,
                            long now, boolean feedCards, java.util.Map<String, String> avatars,
                            List<String[]> channelBar) {
        com.viitube.proxy.proto.ChannelBarProto bar = null;
        com.viitube.proxy.proto.ProtoMessage header = null;
        if (channelBar != null && !channelBar.isEmpty()) {
            // The Subscriptions feed of 12.x: the channels, "ALL" at the end of them (the list
            // of every subscription) and "Videos only" over the feed.
            bar = channelBar(channelBar);
            String label = tr("Videos only");
            header = new com.viitube.proxy.proto.SortMenuProto(label, new String[]{label},
                    new com.viitube.proxy.proto.ProtoMessage[]{browseNavigation("FEsubscriptions", null, null)},
                    0).withoutIcon().header(label);
        }
        return videoList(identifier, title, videos, now, feedCards, avatars, bar, header);
    }

    /** The bar of subscribed channels over a feed, "ALL" at its end (10.x and 12.x alike). */
    private static com.viitube.proxy.proto.ChannelBarProto channelBar(List<String[]> channelBar) {
        List<com.viitube.proxy.proto.ChannelBarProto.Channel> channels =
                new java.util.ArrayList<com.viitube.proxy.proto.ChannelBarProto.Channel>();
        for (String[] channel : channelBar) {
            boolean filter = isClient143853() && channel[0].matches("UC[A-Za-z0-9_-]{22}");
            channels.add(new com.viitube.proxy.proto.ChannelBarProto.Channel(
                    filter ? "FEsubscriptions" : channel[0], channel[1], avatarOrDefault(channel[2]),
                    filter ? SUBSCRIPTION_CHANNEL_PARAMS + channel[0] : null));
        }
        com.viitube.proxy.proto.ChannelBarProto bar =
                new com.viitube.proxy.proto.ChannelBarProto(channels);
        if (useModernFeedLayout()) return bar.withTitles().withAllButton(ALL_CHANNELS, tr("ALL"));
        return bar.withAll(ALL_CHANNELS);
    }

    /** The browse id of the list of every subscribed channel (the bar's "ALL"). */
    static final String ALL_CHANNELS = "FEchannels";
    static final String CHANNEL_LIST_OPEN = "vtp-channel-list-open";
    static final String SUBSCRIPTION_CHANNEL_PARAMS = "vtpsubchannel:";

    /** Native subscription bar, channel action, and channel-specific feed. */
    static byte[] subscriptionChannelFeed(String[] channel, List<String[]> channels,
            List<InnertubeEndpoint.Video> videos, java.util.Map<String, String> avatars,
            long now, String continuation, boolean first) {
        com.viitube.proxy.proto.ProtoWriter list = new com.viitube.proxy.proto.ProtoWriter();
        if (first) {
            com.viitube.proxy.proto.ProtoWriter header = new com.viitube.proxy.proto.ProtoWriter();
            header.writeBytes(2, rawField(65153809, channelListButton(tr("VIEW CHANNEL"),
                    browseNavigation(channel[0], null, "/channel/" + channel[0]).toByteArray())));
            list.writeBytes(1, rawField(117271479, header.toByteArray()));
        }
        if (videos.isEmpty() && first) {
            VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer()
                    .addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                            .addMessage(new VideoListProto.MessageRenderer()
                                    .setText(browseRuns(tr("No videos found")))));
            list.writeBytes(1, rawField(50195462, section.toByteArray()));
        } else {
            for (InnertubeEndpoint.Video video : videos) {
                list.writeBytes(1, videoSections(java.util.Collections.singletonList(video), now,
                        true, avatars).toByteArray());
            }
        }
        if (continuation != null && !continuation.isEmpty()) {
            com.viitube.proxy.proto.ProtoWriter next = new com.viitube.proxy.proto.ProtoWriter();
            next.writeString(1, continuation);
            list.writeBytes(2, rawField(52047593, next.toByteArray()));
        }
        if (!first) return rawField(10, rawField(49399797, list.toByteArray()));
        list.writeMessage(5, channelBar(channels));
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer tab =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer()
                        .setTabIdentifier("FEsubscriptions").setTabTitle(channel[1]).setSelected(1)
                        .setRaw(rawField(4, rawField(49399797, list.toByteArray())));
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer().addTab(
                        new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs()
                                .addTabRender(tab));
        return finishBrowse(browseRoot(), tabs, textHeader(channel[1]));
    }

    /** With a bar over the list (channels, categories) and a header on its first section. */
    static byte[] videoList(String identifier, String title, List<InnertubeEndpoint.Video> videos,
                            long now, boolean feedCards, java.util.Map<String, String> avatars,
                            com.viitube.proxy.proto.ChannelBarProto bar,
                            com.viitube.proxy.proto.ProtoMessage sectionHeader) {
        return videoList(identifier, title, videos, now, feedCards, avatars, bar, sectionHeader, null);
    }

    static final class CreatorShelf {
        String channelId;
        String channelName;
        String avatar;
        List<InnertubeEndpoint.Video> videos;
        boolean metadataComplete;
    }

    /** A native horizontal creator shelf after the third Trending video. */
    static byte[] videoList(String identifier, String title, List<InnertubeEndpoint.Video> videos,
                            long now, boolean feedCards, java.util.Map<String, String> avatars,
                            com.viitube.proxy.proto.ChannelBarProto bar,
                            com.viitube.proxy.proto.ProtoMessage sectionHeader, CreatorShelf creator) {
        boolean showCreator = isClient143853() && "Trending".equals(identifier)
                && creator != null && !creator.videos.isEmpty() && videos.size() >= 3;
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs tab =
                tab(identifier, title, true, 0, videoSections(
                        showCreator ? videos.subList(0, 3) : videos, now, feedCards, avatars));
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData data = tab.getTabRender(0).getContentsEntry(0).getContentArray(0);
        if (bar != null) data.setSubMenu(bar);
        if (sectionHeader != null && data.getCCount() > 0 && data.getC(0).getSectionCount() > 0) {
            data.getC(0).getSection(0).setHeader(sectionHeader);
        }
        if (showCreator) {
            data.addC(creatorShelfPart(creator, now));
            if (videos.size() > 3) {
                data.addC(videoSections(videos.subList(3, videos.size()), now, feedCards, avatars));
            }
        }
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer().addTab(tab);
        return finishBrowse(browseRoot(), tabs, textHeader(title));
    }

    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData creatorShelfPart(CreatorShelf creator, long now) {
        com.viitube.proxy.proto.ProtoWriter list = new com.viitube.proxy.proto.ProtoWriter();
        for (InnertubeEndpoint.Video video : creator.videos) {
            list.writeBytes(1, rawField(120168182, creatorShelfVideo(video, creator.channelName, now)));
        }
        com.viitube.proxy.proto.ProtoWriter badge = new com.viitube.proxy.proto.ProtoWriter();
        badge.writeMessage(1, browseRuns(tr("Creator on the Rise")));
        VideoListProto.BrowseNavigation navigation =
                browseNavigation(creator.channelId, null, "/channel/" + creator.channelId);
        com.viitube.proxy.proto.ProtoWriter avatar = new com.viitube.proxy.proto.ProtoWriter();
        avatar.writeMessage(1, browseThumbnails(creator.avatar, 88, 88));
        avatar.writeMessage(2, navigation);
        com.viitube.proxy.proto.ProtoWriter header = new com.viitube.proxy.proto.ProtoWriter();
        header.writeMessage(1, browseRuns(creator.channelName));
        header.writeBytes(3, rawField(100346611, avatar.toByteArray()));
        header.writeBytes(9, rawField(90380189, badge.toByteArray()));
        header.writeMessage(10, navigation);
        list.writeBytes(4, rawField(120280839, header.toByteArray()));
        VideoListProto.ItemSectionRenderer.IcsContents item =
                new VideoListProto.ItemSectionRenderer.IcsContents().setHorizontalCards(list.toByteArray());
        return tabContent().addSection(new VideoListProto.ItemSectionRenderer().addIcsContent(item));
    }

    private static byte[] creatorShelfVideo(InnertubeEndpoint.Video video, String creatorName, long now) {
        return creatorShelfVideo(video, creatorName, now, true);
    }

    private static byte[] creatorShelfVideo(InnertubeEndpoint.Video video, String creatorName, long now,
                                            boolean showDetails) {
        com.viitube.proxy.proto.ProtoWriter card = new com.viitube.proxy.proto.ProtoWriter();
        String thumbnail = video.thumbnail.isEmpty()
                ? "https://i.ytimg.com/vi/" + video.id + "/mqdefault.jpg" : video.thumbnail;
        card.writeMessage(2, browseThumbnails(thumbnail, 320, 180));
        card.writeMessage(3, browseRuns(video.title));
        card.writeMessage(4, browseRuns(creatorName));
        String age = relativeTime(video.published, now);
        long views = parseCount(video.views);
        String metadata = views > 0 ? shortCount(views, "views") : "";
        if (!age.isEmpty()) metadata = metadata.isEmpty() ? age : metadata + " · " + age;
        if (showDetails && !metadata.isEmpty()) card.writeMessage(5, browseRuns(metadata));
        String duration = lengthText(video.duration);
        if (!duration.isEmpty()) card.writeMessage(6, browseRuns(duration));
        card.writeMessage(7, new VideoListProto.NavigationData().setNavProperties(
                new VideoListProto.NavigationData.NavData().setNavId(video.id)));
        byte[] menu = videoMenu(video.id, video.title);
        if (menu != null) card.writeBytes(14, menu);
        if (!duration.isEmpty()) {
            com.viitube.proxy.proto.ProtoWriter time = new com.viitube.proxy.proto.ProtoWriter();
            time.writeMessage(1, browseRuns(duration));
            card.writeBytes(12, rawField(121720768, time.toByteArray()));
        }
        return card.toByteArray();
    }

    /** UC... channel page: header, Home (latest uploads shelf), Videos and Playlists tabs. */
    /** Apps from this version on get the Community tab of a channel. */
    static final int COMMUNITY_TAB_VERSION = 11;

    private static void channelOwnerActions(VideoListProto.Root.HeaderRender.C4Header header,
                                            boolean own, boolean client2019, String channelId) {
        if (own && client2019) {
            // Field 39 shows the native gear and reserves its row's space. The old in-app
            // editor API is unsupported, so open Studio's channel details editor instead.
            header.setProfileEditor(new VideoListProto.BrowseNavigation().setUrl(
                    new VideoListProto.BrowseNavigation.UrlData().setUrl(
                            "https://studio.youtube.com/channel/" + channelId + "/editing/details")));
        }
    }

    static byte[] channel(ChannelEndpoint.ChannelInfo info, List<InnertubeEndpoint.Video> uploads,
                          List<ChannelEndpoint.PlaylistSummary> playlists, long now,
                          String uploadsToken, List<ChannelEndpoint.Post> posts,
                          int clientMajorVersion, String communityToken, String playlistsToken) {
        return channel(info, uploads, playlists, now, uploadsToken, posts, clientMajorVersion,
                communityToken, playlistsToken, -1, java.util.Collections.<String, String>emptyMap());
    }

    /** With {@code videosSort} 0-2 the Videos tab opens selected, sorted as the menu says. */
    static byte[] channel(ChannelEndpoint.ChannelInfo info, List<InnertubeEndpoint.Video> uploads,
                          List<ChannelEndpoint.PlaylistSummary> playlists, long now,
                          String uploadsToken, List<ChannelEndpoint.Post> posts,
                          int clientMajorVersion, String communityToken, String playlistsToken,
                          int videosSort, java.util.Map<String, String> featuredVideoCounts) {
        String channelId = info.id;
        String name = info.name.isEmpty() ? channelId : info.name;
        VideoListProto.Root root = browseRoot();

        VideoListProto.SubscribeButtonData.SubContents subscribe = new VideoListProto.SubscribeButtonData.SubContents()
                .setChannelId(channelId)
                // Field 3 is "subscribed" (subscribeButtonRenderer afmv.c).
                .setInt3(AccountActions.isSubscribed(channelId) ? 1 : 0).setInt4(1).setInt6(0).setInt8(0)
                .addSubscribeButton(browseRunsBold("SUBSCRIBE"))
                .addSubscribedLabel(browseRunsBold("SUBSCRIBED"))
                .addSubscribeLabel(browseRunsBold("SUBSCRIBE"))
                .addUnsubscribeLabel(browseRunsBold("UNSUBSCRIBE"))
                .addAction(new VideoListProto.SubscribeButtonData.SubContents.SubAction().addSubscr1(
                        new VideoListProto.SubscribeButtonData.SubContents.SubAction.Sub1()
                                .setId(channelId).setParams("b")))
                // The reference server put the unsubscribe action into the subscribe field too.
                .addAction(new VideoListProto.SubscribeButtonData.SubContents.SubAction().addSubscr2(
                        new VideoListProto.SubscribeButtonData.SubContents.SubAction.Sub2()
                                .setId(channelId).setParams("c")))
                .setIdentifier("c4-subscribe");
        channelNotificationBell(subscribe);
        VideoListProto.Root.HeaderRender.C4Header c4 = new VideoListProto.Root.HeaderRender.C4Header()
                .setChannelId(channelId)
                .setChannelName(name)
                .addAvatars(browseThumbnails(largeAvatar(avatarOrDefault(info.avatar)), 240, 240))
                .addSubscribeCount(browseRuns(subscriberText(info.subscribers)));
        // No subscribe button on the account's own channel.
        boolean own = YouTubeAuth.signedIn() && channelId.equals(YouTubeAuth.ownChannel());
        if (!own) c4.addSubscribeButton(new VideoListProto.SubscribeButtonData().addContent(subscribe));
        channelOwnerActions(c4, own, isClient143853(), channelId);
        if (!info.banner.isEmpty()) c4.addMobileBanners(browseThumbnails(info.banner, 1060, 175));
        VideoListProto.Root.HeaderRender header = new VideoListProto.Root.HeaderRender().addChannelHeader(c4);

        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer();
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData home = tabContent();
        // youtube.com's Home tab: the spotlight video, then its shelves. Each goes in a content
        // entry of its own (two in one entry merge into a single message).
        List<VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData> homeParts =
                new java.util.ArrayList<VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer
                        .Tabs.TabRenderer.ContentEntry.ContentData.ContentActualData>();
        if (info.spotlight != null) {
            VideoListProto.ItemSectionRenderer spotlight = new VideoListProto.ItemSectionRenderer();
            VideoListProto.ItemSectionRenderer.IcsContents item = new VideoListProto.ItemSectionRenderer.IcsContents();
            if (clientMajorVersion >= PIVOT_BAR_VERSION) {
                addFeedCard(item, browseFeedVideo(info.spotlight, info.avatar, now));
            } else {
                item.addVideo(browseVideo(info.spotlight, info.avatar, now));
            }
            spotlight.addIcsContent(item);
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                    .ContentEntry.ContentData.ContentActualData part = tabContent();
            part.addSection(spotlight);
            homeParts.add(part);
        }
        List<String[]> featuredChannels = new java.util.ArrayList<String[]>();
        for (ChannelEndpoint.HomeShelf shelf : info.shelves) {
            VideoListProto.ShelfRenderer.Contents.ShelfContents shelfContents =
                    new VideoListProto.ShelfRenderer.Contents.ShelfContents();
            for (int i = 0; i < shelf.videos.size() && i < 12; i++) {
                shelfContents.addContent(new VideoListProto.ShelfRenderer.Contents.ShelfContents.ShelfContentsContents()
                        .addVideo(browseVideo(shelf.videos.get(i), info.avatar, now)));
            }
            for (int i = 0; i < shelf.playlists.size() && i < 12; i++) {
                ChannelEndpoint.PlaylistSummary playlist = shelf.playlists.get(i);
                shelfContents.addContent(new VideoListProto.ShelfRenderer.Contents.ShelfContents.ShelfContentsContents()
                        .addPlaylist(browsePlaylist(playlist.id, playlist.title, name, channelId,
                                playlist.count, playlist.firstVideoId, playlist.thumbnail)));
            }
            for (String[] channel : shelf.channels) {
                String videos = featuredVideoCounts.get(channel[0]);
                if (videos != null && !videos.isEmpty() && (channel.length < 5 || channel[4].isEmpty())) {
                    featuredChannels.add(new String[]{channel[0], channel[1], channel[2], channel[3], videos});
                } else {
                    featuredChannels.add(channel);
                }
                shelfContents.addContent(new VideoListProto.ShelfRenderer.Contents.ShelfContents.ShelfContentsContents()
                        .addChannel(browseChannel(channel)));
            }
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                    .ContentEntry.ContentData.ContentActualData part = tabContent();
            part.addShelf(new VideoListProto.ShelfRenderer()
                    .setHeader(new VideoListProto.ShelfRenderer.ShelfHeader().addContent(
                            new VideoListProto.ShelfRenderer.ShelfHeader.Contents().setShelfName(shelf.title)))
                    .setContent(new VideoListProto.ShelfRenderer.Contents().setShelfContent(shelfContents)));
            homeParts.add(part);
        }
        if (!homeParts.isEmpty()) {
            home = homeParts.remove(0);
        } else if (!uploads.isEmpty()) {
            VideoListProto.ShelfRenderer.Contents.ShelfContents shelfContents =
                    new VideoListProto.ShelfRenderer.Contents.ShelfContents();
            for (int i = 0; i < uploads.size() && i < 10; i++) {
                shelfContents.addContent(new VideoListProto.ShelfRenderer.Contents.ShelfContents.ShelfContentsContents()
                        .addVideo(browseVideo(uploads.get(i), info.avatar, now)));
            }
            home.addShelf(new VideoListProto.ShelfRenderer()
                    .setHeader(new VideoListProto.ShelfRenderer.ShelfHeader().addContent(
                            new VideoListProto.ShelfRenderer.ShelfHeader.Contents().setShelfName("Latest uploads")))
                    .setContent(new VideoListProto.ShelfRenderer.Contents().setShelfContent(shelfContents)));
        }
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs homeTab =
                tab("Home", "Home", videosSort < 0, 0, home);
        for (VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData part : homeParts) {
            homeTab.getTabRender(0).getContentsEntry(0).getContentArray(0).addC(part);
        }
        tabs.addTab(homeTab);

        if (!uploads.isEmpty()) {
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs videos =
                    tab("Videos", "Videos", videosSort >= 0, 0, videoSection(uploads, info.avatar, now), uploadsToken);
            videos.getTabRender(0).getContentsEntry(0).getContentArray(0).getC(0).getSection(0)
                    .setHeader(sortMenu(channelId, Math.max(0, videosSort)).header(tr("Uploads")));
            tabs.addTab(videos);
        }

        if (!playlists.isEmpty()) {
            VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer();
            for (ChannelEndpoint.PlaylistSummary playlist : playlists) {
                section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents().addPlaylist(
                        browsePlaylist(playlist.id, playlist.title, name, channelId, playlist.count,
                                playlist.firstVideoId, playlist.thumbnail)));
            }
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                    .ContentEntry.ContentData.ContentActualData content = tabContent();
            content.addSection(section);
            tabs.addTab(tab("Playlists", "Playlists", false, 0, content, playlistsToken));
        }

        if (clientMajorVersion >= COMMUNITY_TAB_VERSION && !posts.isEmpty()) {
            VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer();
            for (ChannelEndpoint.Post post : posts) {
                section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                        .addPost(communityPost(post)));
            }
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                    .ContentEntry.ContentData.ContentActualData content = tabContent();
            content.addSection(section);
            tabs.addTab(tab("Community", "Community", false, 0, content, communityToken));
        }

        tabs.addTab(featuredChannelsTab(featuredChannels, info.homeLoaded));

        if (clientMajorVersion >= COMMUNITY_TAB_VERSION && (!info.description.isEmpty()
                || !info.joined.isEmpty() || !info.views.isEmpty() || !info.links.isEmpty())) {
            VideoListProto.AboutRenderer about = channelAbout(info);
            VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer();
            section.setHeader(new com.viitube.proxy.proto.SortMenuProto.TitleHeader(tr("About")));
            section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents().addAbout(about));
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                    .ContentEntry.ContentData.ContentActualData content = tabContent();
            content.addSection(section);
            tabs.addTab(tab("About", tr("About"), false, 0, content));
        }
        return finishBrowse(root, tabs, header);
    }

    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs featuredChannelsTab(
            List<String[]> channels, boolean homeLoaded) {
        VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer();
        java.util.Set<String> seen = new java.util.HashSet<String>();
        for (String[] channel : channels) {
            if (!seen.add(channel[0])) continue;
            section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                    .addChannel(featuredChannel(channel)));
        }
        if (seen.isEmpty()) {
            String message = homeLoaded ? "This channel doesn't feature any other channels."
                    : "Couldn't load featured channels.";
            section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                    .addMessage(new VideoListProto.MessageRenderer().setText(browseRuns(tr(message)))));
        }
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData content = tabContent();
        content.addSection(section);
        return tab("Channels", tr("Channels"), false, 0, content);
    }

    private static VideoListProto.AboutRenderer channelAbout(ChannelEndpoint.ChannelInfo info) {
        VideoListProto.AboutRenderer about = new VideoListProto.AboutRenderer()
                .addChannelDescription(linkedBrowseRuns(info.description));
        if (!info.joined.isEmpty()) about.addJoinDate(browseRuns(info.joined));
        if (!info.views.isEmpty()) {
            java.util.regex.Matcher number = java.util.regex.Pattern
                    .compile("\\p{Nd}+(?:[,.\\u00a0\\u202f ]\\p{Nd}+)*").matcher(info.views);
            VideoListProto.TextRuns views = new VideoListProto.TextRuns();
            if (number.find()) {
                if (number.start() > 0) views.addRun(new VideoListProto.TextRuns.TextRun()
                        .setText(info.views.substring(0, number.start())));
                views.addRun(new VideoListProto.TextRuns.TextRun().setText(number.group()).setBold(1));
                if (number.end() < info.views.length()) views.addRun(new VideoListProto.TextRuns.TextRun()
                        .setText(info.views.substring(number.end())));
            } else {
                views.addRun(new VideoListProto.TextRuns.TextRun().setText(info.views));
            }
            about.addTotalViews(views);
        }
        for (String[] link : info.links) {
            String label = link[0].isEmpty() ? link[1] : link[0];
            String url = link[1].toLowerCase(Locale.US).startsWith("http") ? link[1] : "https://" + link[1];
            about.addSite(new VideoListProto.AboutRenderer.ExternalSite().addName(browseRuns(label))
                    .setEndpoint(new AndroidFullNextProto.NavigationData().setUrl(url)));
        }
        return about;
    }

    /** The 2019 client's channel_list_item and mysubs_content_filter, not channel cards. */
    static byte[] nativeChannelList(List<String[]> channels, int sort, boolean manage, boolean reload) {
        List<String[]> ordered = new java.util.ArrayList<String[]>(channels);
        if (sort == 1) {
            java.util.Collections.sort(ordered, new java.util.Comparator<String[]>() {
                @Override public int compare(String[] a, String[] b) {
                    return Boolean.compare(channelHasNewContent(b), channelHasNewContent(a));
                }
            });
        } else if (sort == 2) {
            final java.text.Collator collator = java.text.Collator.getInstance();
            java.util.Collections.sort(ordered, new java.util.Comparator<String[]>() {
                @Override public int compare(String[] a, String[] b) {
                    return collator.compare(a[1], b[1]);
                }
            });
        }
        com.viitube.proxy.proto.ProtoWriter list = new com.viitube.proxy.proto.ProtoWriter();
        list.writeBytes(1, channelListSpacing());
        list.writeBytes(1, rawField(117271479, channelListFilter(sort, manage)));
        list.writeBytes(1, channelListSpacing());
        com.viitube.proxy.proto.ProtoWriter section = new com.viitube.proxy.proto.ProtoWriter();
        for (String[] channel : ordered) {
            com.viitube.proxy.proto.ProtoWriter row = new com.viitube.proxy.proto.ProtoWriter();
            row.writeMessage(1, browseRuns(channel[1]));
            row.writeMessage(2, browseThumbnails(avatarOrDefault(channel[2]), 88, 88));
            row.writeMessage(3, browseNavigation(channel[0], CHANNEL_LIST_OPEN, "/channel/" + channel[0]));
            com.viitube.proxy.proto.ProtoWriter status = new com.viitube.proxy.proto.ProtoWriter();
            status.writeInt32(1, YouTubeAuth.channelDotRead(channel[0]) ? 0 : 1);
            row.writeBytes(8, status.toByteArray());
            row.writeString(12, channel[0]);
            if (manage) {
                VideoListProto.SubscribeButtonData.SubContents.SubAction action =
                        new VideoListProto.SubscribeButtonData.SubContents.SubAction().addSubscr2(
                                new VideoListProto.SubscribeButtonData.SubContents.SubAction.Sub2()
                                        .setId(channel[0]).setParams("c"));
                row.writeBytes(11, rawField(65153809,
                        channelListButton(tr("UNSUBSCRIBE"), action.toByteArray())));
            }
            section.writeBytes(1, rawField(48694381, row.toByteArray()));
        }
        list.writeBytes(1, rawField(50195462, section.toByteArray()));
        if (reload) return rawField(10, rawField(49399797, list.toByteArray()));
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer tab =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer()
                        .setTabIdentifier(ALL_CHANNELS).setTabTitle(tr("Channel list")).setSelected(1)
                        .setRaw(rawField(4, rawField(49399797, list.toByteArray())));
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer().addTab(
                        new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs()
                                .addTabRender(tab));
        return finishBrowse(browseRoot(), tabs, textHeader(tr("Channel list")));
    }

    private static boolean channelHasNewContent(String[] channel) {
        return channel.length > 3 && "1".equals(channel[3]);
    }

    private static byte[] channelListSpacing() {
        // The native rich-section separator can have zero line thickness and padded insets.
        com.viitube.proxy.proto.ProtoWriter spacer = new com.viitube.proxy.proto.ProtoWriter();
        spacer.writeBool(1, true);
        spacer.writeFixed32(2, Float.floatToIntBits(4f));
        spacer.writeFixed32(3, Float.floatToIntBits(4f));
        spacer.writeFixed32(4, Float.floatToIntBits(0f));
        return rawField(119956144, rawField(11, spacer.toByteArray()));
    }

    private static byte[] channelListFilter(int selected, boolean manage) {
        com.viitube.proxy.proto.ProtoWriter menu = new com.viitube.proxy.proto.ProtoWriter();
        String[] labels = {"Most relevant", "New activity", "A-Z"};
        for (int i = 0; i < labels.length; i++) {
            com.viitube.proxy.proto.ProtoWriter item = new com.viitube.proxy.proto.ProtoWriter();
            item.writeString(1, tr(labels[i]));
            item.writeBool(2, i == selected);
            com.viitube.proxy.proto.ProtoWriter continuation = new com.viitube.proxy.proto.ProtoWriter();
            continuation.writeString(1, "vtp1|cl|0|" + i + ":" + (manage ? "1" : "0"));
            item.writeBytes(3, rawField(60487319, continuation.toByteArray()));
            menu.writeBytes(1, item.toByteArray());
        }
        com.viitube.proxy.proto.ProtoWriter filter = new com.viitube.proxy.proto.ProtoWriter();
        filter.writeBytes(6, rawField(76818770, menu.toByteArray()));
        filter.writeBytes(2, rawField(65153809, channelListButton(tr(manage ? "DONE" : "MANAGE"),
                browseNavigation(ALL_CHANNELS, "vtpchannels:" + selected + ":" + (manage ? "0" : "1"),
                        null).toByteArray())));
        return filter.toByteArray();
    }

    private static byte[] channelListButton(String label, byte[] endpoint) {
        com.viitube.proxy.proto.ProtoWriter button = new com.viitube.proxy.proto.ProtoWriter();
        button.writeInt32(1, 13);
        button.writeInt32(2, 1);
        button.writeBytes(5, formattedBytes(label));
        button.writeBytes(9, endpoint);
        return button.toByteArray();
    }

    /** A page listing channels ({id, name, avatar}), as cards opening them. */
    static byte[] channelList(String identifier, String title, List<String[]> channels) {
        VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer();
        for (String[] channel : channels) {
            section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents().addChannel(
                    browseChannel(new String[]{channel[0], channel[1], channel[2], ""})));
        }
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData content = tabContent();
        content.addSection(section);
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer()
                        .addTab(tab(identifier, title, true, 0, content));
        return finishBrowse(browseRoot(), tabs, textHeader(title));
    }

    /** A channel card from {id, name, avatar, subscribers}; tapping it opens the channel. */
    private static VideoListProto.ChannelRenderer browseChannel(String[] channel) {
        VideoListProto.ChannelRenderer renderer = new VideoListProto.ChannelRenderer()
                .setId(channel[0])
                .setName(browseRuns(channel[1]))
                // The channel card (acgf, hlu) shows its title from field 9.
                .setName2(browseRuns(channel[1]))
                .setAvatar(browseThumbnails(avatarOrDefault(channel[2]), 88, 88))
                .setAvatar2(browseThumbnails(avatarOrDefault(channel[2]), 176, 176))
                .setNavigation(browseNavigation(channel[0], null, "/channel/" + channel[0]));
        String subscribers = subscriberText(channel[3]);
        if (!subscribers.isEmpty()) renderer.setSubCount(browseRuns(subscribers));
        return renderer;
    }

    private static VideoListProto.ChannelRenderer featuredChannel(String[] channel) {
        VideoListProto.ChannelRenderer renderer = browseChannel(channel);
        if (!isClient143853()) return renderer;
        String counts = subscriberText(channel[3]);
        String videos = channel.length > 4 ? channel[4] : "";
        if (!videos.isEmpty()) {
            if (videos.matches("[0-9][0-9, .]*")) videos = videoCount(videos);
            counts += (counts.isEmpty() ? "" : " · ") + videos;
        }
        renderer.setName(null).setAvatar2(null).setSubCount(counts.isEmpty() ? null : browseRuns(counts));
        if (!(YouTubeAuth.signedIn() && channel[0].equals(YouTubeAuth.ownChannel()))) {
            renderer.setSubscribeButton(browseSubscribeButton(channel[0], "featured-subscribe").toByteArray());
        }
        return renderer;
    }

    /**
     * One post of a channel's Community tab, as the post renderer the apps draw with their
     * comment view: who wrote it with their picture, the text, when it was written, and the
     * picture attached to it when it has one.
     */
    private static VideoListProto.CommunityPostThreadRenderer communityPost(ChannelEndpoint.Post post) {
        String postParams = isClient143853()
                ? NotificationCommentPage.postParams(post.authorId, post.id) : "";
        byte[] postNavigation = postParams.isEmpty() ? null
                : browseNavigation("FEpost_detail", postParams, null).toByteArray();
        VideoListProto.CommunityPostRenderer renderer = new VideoListProto.CommunityPostRenderer()
                .setPostId(post.id)
                .setAuthor(browseRuns(post.author))
                .setAuthorThumbnail(browseThumbnails(avatarOrDefault(post.avatar), 88, 88))
                .setContent(post.runs.isEmpty() ? browseRuns(post.text) : postRuns(post.runs));
        if (supportsNativeCommunityPosts()) {
            // commentRenderer.displayStyles = 59; style 1 selects the native backstage_post layout.
            renderer.addRawField(59, iconBytes(1));
            if (postNavigation != null) renderer.addRawField(32, postNavigation);
        }
        if (!post.authorId.isEmpty()) {
            renderer.setAuthorEndpoint(browseNavigation(post.authorId, null, null));
        }
        boolean poll = supportsNativeCommunityPosts() && post.poll != null;
        String published = post.published;
        boolean toolbar = YouTubeAuth.signedIn()
                && !post.likeAction.isEmpty() && !post.dislikeAction.isEmpty();
        if (toolbar) {
            // The comment view's own row: like and dislike toggles with the like count next to
            // them, and the comment count on the reply button.
            renderer.setPublishedTime(browseRuns(published));
            renderer.addRawField(10, postActionButtons(post, postNavigation));
            renderer.addRawField(28, formattedBytes(post.likes.isEmpty() ? "0" : post.likes));
        } else if (supportsNativeCommunityPosts() && !YouTubeAuth.signedIn()) {
            renderer.setPublishedTime(browseRuns(published));
            renderer.addRawField(10, signedOutCommentButtons(post.likes, post.comments, null,
                    postNavigation, true));
            renderer.addRawField(28, formattedBytes(post.likes.isEmpty() ? "0" : post.likes));
        } else {
            StringBuilder line = new StringBuilder();
            if (!published.isEmpty()) line.append(published);
            // Likes, dislikes and comments, the counts the post's line showed. YouTube no longer
            // publishes dislikes and Return YouTube Dislike only knows videos, so that one is 0.
            if (line.length() > 0) line.append(" \u00b7 ");
            line.append(post.likes.isEmpty() ? "0" : post.likes).append(' ').append(tr("likes"));
            line.append(" \u00b7 0 ").append(tr("dislikes"));
            if (!post.comments.isEmpty()) {
                line.append(" \u00b7 ").append(post.comments).append(' ').append(tr("comments"));
            }
            if (line.length() > 0) renderer.setPublishedTime(browseRuns(line.toString()));
        }
        if (!post.id.isEmpty()) renderer.addRawField(8, postMenu(post));
        if (poll) {
            renderer.setPoll(true);
            renderer.addRawField(24, rawField(99391126, post.poll.renderer()));
        } else if (post.video != null) {
            if (supportsNativeCommunityPosts()) {
                renderer.addRawField(24, rawField(50577878, communityVideo(post.video)));
            } else {
                renderer.addRawField(24, rawField(50630979,
                        browseVideo(post.video, post.video.channelAvatar, System.currentTimeMillis()).toByteArray()));
            }
        } else if (!post.image.isEmpty()) {
            VideoListProto.CommunityPostRenderer.Attachment.Image image =
                    new VideoListProto.CommunityPostRenderer.Attachment.Image()
                            .setPicture(browseThumbnails(post.image, post.imageWidth, post.imageHeight));
            // A tap opens the picture at full size, in the app's viewer (it takes the largest
            // copy of the picture up to 4096 pixels).
            String full = post.imageFull.isEmpty() ? post.image : post.imageFull;
            if (!post.imageFull.isEmpty() && !post.imageFull.equals(post.image)) {
                image.getPicture().addThumb(new VideoListProto.Thumbnails.Thumbnail()
                        .setUrl(post.imageFull).setWidth(post.imageFullWidth).setHeight(post.imageFullHeight));
            }
            image.setEndpoint(new AndroidFullNextProto.NavigationData().setUrl(full));
            renderer.setImageViewer(true);
            renderer.setBackstageAttachment(new VideoListProto.CommunityPostRenderer.Attachment()
                    .addBackstageImage(image));
        }
        return new VideoListProto.CommunityPostThreadRenderer().setPost(
                new VideoListProto.CommunityPostThreadRenderer.PostWrapper().setPost(renderer));
    }

    private static byte[] communityVideo(InnertubeEndpoint.Video video) {
        com.viitube.proxy.proto.ProtoWriter card = new com.viitube.proxy.proto.ProtoWriter();
        card.writeString(1, video.id);
        card.writeMessage(2, new VideoListProto.Thumbnails()
                .addThumb(new VideoListProto.Thumbnails.Thumbnail()
                        .setUrl(maxresThumbnail(video.id)).setWidth(1280).setHeight(720))
                .addThumb(new VideoListProto.Thumbnails.Thumbnail()
                        .setUrl(hqThumbnail(video.id)).setWidth(480).setHeight(360)));
        card.writeMessage(3, browseRuns(video.title));
        String age = relativeTime(video.published, System.currentTimeMillis());
        if (!video.views.isEmpty() && !age.isEmpty()) card.writeMessage(6, browseRuns(age));
        if (!video.duration.isEmpty()) card.writeMessage(7, browseRuns(lengthText(video.duration)));
        card.writeMessage(9, new VideoListProto.NavigationData().setNavProperties(
                new VideoListProto.NavigationData.NavData().setNavId(video.id)));
        if (!video.channel.isEmpty()) card.writeMessage(18, browseRuns(video.channel));
        if (!video.views.isEmpty()) card.writeMessage(26, browseRuns(video.views));
        else if (!age.isEmpty()) card.writeMessage(26, browseRuns(age));
        return card.toByteArray();
    }

    // A post's row of the comment view (12.45.56): commentRenderer acey field 10 = union acec
    // {commentActionButtonsRenderer aceb, ext 66744747}: likeButton = 1, replyButton = 2,
    // dislikeButton = 7, each a button union abxg (buttonRenderer abxa 65153809, toggle afqg
    // 79971800). The row is drawn only with both toggles. A toggle (afqg): isToggled = 3, icon =
    // 5, endpoint = 7, toggled icon = 8, toggled endpoint = 10 (run when tapped while toggled).
    // The endpoints are performCommentActionEndpoint (acdz 65929205, aemq {action = 1}); the app
    // sends the action to comment/perform_comment_action, which the proxy passes to youtube.com.
    private static final int PERFORM_COMMENT_ACTION = 65929205;
    private static final int ICON_COMMENT = 243;

    private static byte[] postActionButtons(ChannelEndpoint.Post post, byte[] replyEndpoint) {
        boolean liked = "LIKE".equals(post.voteStatus);
        String base = post.likes.isEmpty() ? "0" : post.likes;
        return actionButtons(post.voteStatus, post.likeAction, post.unlikeAction, post.dislikeAction,
                post.undislikeAction, liked ? base : bumpCount(base, 1),
                liked ? bumpCount(base, -1) : base, post.comments, null, replyEndpoint, true);
    }

    /**
     * The action row of the comment view (aceb, see above) for a post or a comment: like and
     * dislike toggles carrying youtube.com's action tokens, and the reply button with the reply
     * count. {@code withLike}/{@code withoutLike} are the like counts shown after a tap.
     */
    private static byte[] actionButtons(String voteStatus, String likeAction, String unlikeAction,
                                        String dislikeAction, String undislikeAction,
                                        String withLike, String withoutLike, String replies,
                                        byte[] creatorHeart, byte[] replyEndpoint, boolean showReply) {
        com.viitube.proxy.proto.ProtoWriter buttons = new com.viitube.proxy.proto.ProtoWriter(); // aceb
        buttons.writeBytes(1, rawField(79971800, postToggle("LIKE".equals(voteStatus), ICON_LIKE,
                ICON_LIKE_SELECTED, likeAction, withLike, unlikeAction, withoutLike)));
        if (showReply) {
            com.viitube.proxy.proto.ProtoWriter reply = new com.viitube.proxy.proto.ProtoWriter();
            if (replies != null && !replies.isEmpty()) reply.writeBytes(5, formattedBytes(replies));
            reply.writeBytes(8, iconBytes(ICON_COMMENT));
            if (replyEndpoint != null) reply.writeBytes(9, replyEndpoint);
            buttons.writeBytes(2, rawField(65153809, reply.toByteArray()));
        }
        buttons.writeBytes(7, rawField(79971800, postToggle("DISLIKE".equals(voteStatus),
                ICON_DISLIKE, ICON_DISLIKE_SELECTED, dislikeAction, withoutLike,
                undislikeAction, withoutLike)));
        if (creatorHeart != null) buttons.writeBytes(15, creatorHeart);
        return rawField(66744747, buttons.toByteArray());                            // acec
    }

    /** A plain count moved by {@code delta}; "172K" and the like stay as they are. */
    private static String bumpCount(String count, int delta) {
        if (!count.matches("[0-9]{1,9}")) return count;
        return Long.toString(Math.max(0, Long.parseLong(count) + delta));
    }

    private static byte[] postToggle(boolean toggled, int icon, int toggledIcon, String action,
                                     String actionCount, String undo, String undoCount) {
        com.viitube.proxy.proto.ProtoWriter toggle = new com.viitube.proxy.proto.ProtoWriter();  // afqg
        if (toggled) toggle.writeBool(3, true);
        toggle.writeBytes(5, iconBytes(icon));
        toggle.writeBytes(7, commentAction(action, actionCount));
        toggle.writeBytes(8, iconBytes(toggledIcon));
        toggle.writeBytes(10, commentAction(undo.isEmpty() ? action : undo, undoCount));
        return toggle.toByteArray();
    }

    private static byte[] signedOutCommentButtons(String likes, String replies, byte[] creatorHeart,
                                                  byte[] replyEndpoint, boolean showReply) {
        com.viitube.proxy.proto.ProtoWriter buttons = new com.viitube.proxy.proto.ProtoWriter();
        buttons.writeBytes(1, rawField(79971800, signedOutCommentToggle(ICON_LIKE, ICON_LIKE_SELECTED, likes)));
        if (showReply) {
            com.viitube.proxy.proto.ProtoWriter reply = new com.viitube.proxy.proto.ProtoWriter();
            if (replies != null && !replies.isEmpty()) reply.writeBytes(5, formattedBytes(replies));
            reply.writeBytes(8, iconBytes(ICON_COMMENT));
            if (replyEndpoint != null) reply.writeBytes(9, replyEndpoint);
            buttons.writeBytes(2, rawField(65153809, reply.toByteArray()));
        }
        buttons.writeBytes(7, rawField(79971800, signedOutCommentToggle(ICON_DISLIKE, ICON_DISLIKE_SELECTED, "")));
        if (creatorHeart != null) buttons.writeBytes(15, creatorHeart);
        return rawField(66744747, buttons.toByteArray());
    }

    private static byte[] signedOutCommentToggle(int icon, int selectedIcon, String count) {
        com.viitube.proxy.proto.ProtoWriter toggle = new com.viitube.proxy.proto.ProtoWriter();
        byte[] signIn = rawField(49706687, new byte[0]);
        toggle.writeBytes(5, iconBytes(icon));
        if (count != null && !count.isEmpty()) toggle.writeBytes(6, formattedBytes(count));
        toggle.writeBytes(7, signIn);
        toggle.writeBytes(8, iconBytes(selectedIcon));
        toggle.writeBytes(10, signIn);
        toggle.writeBytes(17, signIn);
        return toggle.toByteArray();
    }

    /**
     * performCommentActionEndpoint aemq {action = 1, actions = 2}. The app reads the first of
     * the actions without checking there is one, so it always carries the count update: acdz
     * 119065485 (afty {text = 1}), the like count the row shows afterwards.
     */
    private static byte[] commentAction(String action, String count) {
        com.viitube.proxy.proto.ProtoWriter update = new com.viitube.proxy.proto.ProtoWriter();  // afty
        update.writeBytes(1, formattedBytes(count));
        com.viitube.proxy.proto.ProtoWriter endpoint = new com.viitube.proxy.proto.ProtoWriter(); // aemq
        endpoint.writeString(1, action);
        endpoint.writeBytes(2, rawField(119065485, update.toByteArray()));
        return rawField(PERFORM_COMMENT_ACTION, endpoint.toByteArray());               // acdz
    }

    /**
     * The post's ⋮ menu (commentRenderer field 8, menuRenderer aeal 66439850 -> aeaj {items = 1,
     * each aeah 66441108 -> menu item aeai {text = 1, icon = 2, endpoint = 3}}): Share, which
     * shares the post's address.
     */
    private static byte[] postMenu(ChannelEndpoint.Post post) {
        return shareMenu("https://www.youtube.com/post/" + post.id);
    }

    private static byte[] shareMenu(String address) {
        com.viitube.proxy.proto.ProtoWriter share = new com.viitube.proxy.proto.ProtoWriter();   // aeai
        share.writeBytes(1, formattedBytes(tr("Share")));
        share.writeBytes(2, iconBytes(ICON_SHARE));
        AndroidFullNextProto.ButtonEndpoint.ShareIntent intent = new AndroidFullNextProto.ButtonEndpoint.ShareIntent()
                .setType("text/plain")
                .setChooserTitle(tr("Share"))
                .addExtras(new AndroidFullNextProto.ButtonEndpoint.ShareIntent.Extra()
                        .setKey("android.intent.extra.TEXT").setValue(address));
        AndroidFullNextProto.ButtonEndpoint endpoint = isClient143853()
                ? nativeShareEndpoint(address, "")
                : new AndroidFullNextProto.ButtonEndpoint().setShare(intent);
        share.writeBytes(3, endpoint.toByteArray());
        com.viitube.proxy.proto.ProtoWriter menu = new com.viitube.proxy.proto.ProtoWriter();    // aeaj
        menu.writeBytes(1, rawField(66441108, share.toByteArray()));
        return rawField(66439850, menu.toByteArray());                                 // aeal
    }

    private static byte[] commentMenu(InnertubeEndpoint.Comment comment, String address) {
        String action = CommentActions.deleteAction(comment);
        if (action.isEmpty()) return shareMenu(address);
        com.viitube.proxy.proto.ProtoWriter share = new com.viitube.proxy.proto.ProtoWriter();
        share.writeBytes(1, formattedBytes(tr("Share")));
        share.writeBytes(2, iconBytes(ICON_SHARE));
        share.writeBytes(3, nativeShareEndpoint(address, "").toByteArray());
        com.viitube.proxy.proto.ProtoWriter delete = new com.viitube.proxy.proto.ProtoWriter();
        delete.writeBytes(1, formattedBytes(tr("Delete")));
        delete.writeBytes(3, rawField(PERFORM_COMMENT_ACTION, stringField(1, action)));
        com.viitube.proxy.proto.ProtoWriter menu = new com.viitube.proxy.proto.ProtoWriter();
        menu.writeBytes(1, rawField(66441108, share.toByteArray()));
        menu.writeBytes(1, rawField(66441108, delete.toByteArray()));
        return rawField(66439850, menu.toByteArray());
    }

    /** The addToPlaylistEndpoint of a NavigationEndpoint (acdz 69487224, abpa {videoId = 1}). */
    private static final int ADD_TO_PLAYLIST_ENDPOINT = 69487224;

    /**
     * A video's menu (menuRenderer aeal 66439850 -> aeaj {items = 1, each aeah 66441108 ->
     * aeai {text = 1, icon = 2, endpoint = 3}}): Save to playlist (the app's own dialog, which
     * lists the account's playlists) when signed in, and Share.
     */
    static byte[] videoMenu(String videoId, String title) {
        com.viitube.proxy.proto.ProtoWriter menu = new com.viitube.proxy.proto.ProtoWriter();    // aeaj
        if (YouTubeAuth.signedIn()) {
            com.viitube.proxy.proto.ProtoWriter save = new com.viitube.proxy.proto.ProtoWriter(); // aeai
            save.writeBytes(1, formattedBytes(tr("Save to playlist")));
            save.writeBytes(2, iconBytes(ICON_ADDTO));
            save.writeBytes(3, rawField(ADD_TO_PLAYLIST_ENDPOINT, stringField(1, videoId)));
            menu.writeBytes(1, rawField(66441108, save.toByteArray()));
        }
        if (shareIntentKnown()) {
            com.viitube.proxy.proto.ProtoWriter share = new com.viitube.proxy.proto.ProtoWriter(); // aeai
            share.writeBytes(1, formattedBytes(tr("Share")));
            share.writeBytes(2, iconBytes(ICON_SHARE));
            share.writeBytes(3, shareEndpoint(videoId, title).toByteArray());
            menu.writeBytes(1, rawField(66441108, share.toByteArray()));
        }
        byte[] items = menu.toByteArray();
        // No item, no ⋮: the app shows the button for any menu, even an empty one.
        return items.length == 0 ? null : rawField(66439850, items);
    }

    /** The post's text as runs, the linked ones opening their address. */
    private static VideoListProto.TextRuns postRuns(List<String[]> pieces) {
        VideoListProto.TextRuns runs = new VideoListProto.TextRuns();
        for (String[] piece : pieces) {
            VideoListProto.TextRuns.TextRun run = new VideoListProto.TextRuns.TextRun().setText(piece[0]);
            if (piece[1] != null) run.setNavigation(new AndroidFullNextProto.NavigationData().setUrl(piece[1]));
            runs.addRun(run);
        }
        return runs;
    }

    private static byte[] rawField(int field, byte[] value) {
        com.viitube.proxy.proto.ProtoWriter writer = new com.viitube.proxy.proto.ProtoWriter();
        writer.writeBytes(field, value);
        return writer.toByteArray();
    }

    /** FormattedString addp with one run. */
    private static byte[] formattedBytes(String text) {
        com.viitube.proxy.proto.ProtoWriter run = new com.viitube.proxy.proto.ProtoWriter();
        run.writeString(1, text);
        return rawField(1, run.toByteArray());
    }

    private static byte[] iconBytes(int iconType) {
        com.viitube.proxy.proto.ProtoWriter icon = new com.viitube.proxy.proto.ProtoWriter();
        icon.writeInt32(1, iconType);
        return icon.toByteArray();
    }

    /** "1.2M subscribers" from YouTube's label ("1.23M subscribers") or a plain number. */
    static String subscriberText(String subscribers) {
        if (subscribers == null || subscribers.trim().isEmpty()) return "";
        return shortCount(parseCount(subscribers), "subscribers");
    }

    // The playlist header's buttons (playlistHeaderRenderer aesr of 12.45.56, drawn by gbk).
    private static final int ICON_PLAYLIST_ADD = 46;
    private static final int ICON_OFFLINE_DOWNLOAD = 147;
    private static final int ICON_PLAY = 247;
    private static final int WATCH_ENDPOINT = 48687757;   // acdz {videoId 1, playlistId 2, index 3}
    private static final int LIKE_ENDPOINT = 63158558;    // acdz adqn {status 1, target 2}

    /**
     * The red play button floating over the header's edge (field 50: union aeso {95228729: adjm
     * {icon = 1, endpoint = 2, accessibility = 4}}, drawn by the app's fab controller dla; its
     * endpoint a watchEndpoint of the first video in the playlist). Field 47 is the share
     * button's endpoint, not this. For the signed-in
     * account the save toggle (field 45: union abxg {toggle afqg 79971800}), whose endpoints
     * like/removelike the playlist (adqn target adqq {playlistId = 2}). Watch later and Liked
     * videos are the account's own lists and have no save toggle.
     */
    private static void addPlaylistButtons(VideoListProto.Root.HeaderRender.VlHeader vl, String playlistId,
                                           PlaylistEndpoint.Playlist playlist) {
        if (!playlist.videos.isEmpty()) {
            com.viitube.proxy.proto.ProtoWriter watch = new com.viitube.proxy.proto.ProtoWriter();
            watch.writeString(1, playlist.videos.get(0).id);
            watch.writeString(2, playlistId);
            com.viitube.proxy.proto.ProtoWriter play = new com.viitube.proxy.proto.ProtoWriter(); // adjm
            play.writeBytes(1, iconBytes(ICON_PLAY));
            play.writeBytes(2, rawField(WATCH_ENDPOINT, watch.toByteArray()));
            play.writeBytes(4, stringField(1, tr("Play all")));
            vl.addRawField(50, rawField(95228729, play.toByteArray()));
            // 10.x: its round Play all button opens the header's field 2 (kau.b).
            if (!shareIntentKnown()) vl.addRawField(2, rawField(WATCH_ENDPOINT, watch.toByteArray()));
        }
        if (YouTubeAuth.signedIn() && !playlistId.equals("WL") && !playlistId.equals("LL")) {
            com.viitube.proxy.proto.ProtoWriter toggle = new com.viitube.proxy.proto.ProtoWriter(); // afqg
            toggle.writeBytes(5, iconBytes(ICON_PLAYLIST_ADD));
            toggle.writeBytes(7, playlistLike(playlistId, 0));
            toggle.writeBytes(8, iconBytes(ICON_PLAYLIST_ADD));
            toggle.writeBytes(10, playlistLike(playlistId, 2));
            vl.addRawField(45, rawField(79971800, toggle.toByteArray()));
        }
    }

    /** likeEndpoint for a playlist: status 0 like, 2 remove the like. */
    private static byte[] playlistLike(String playlistId, int status) {
        com.viitube.proxy.proto.ProtoWriter like = new com.viitube.proxy.proto.ProtoWriter();     // adqn
        if (status != 0) like.writeInt32(1, status);
        like.writeBytes(2, stringField(2, playlistId));
        return rawField(LIKE_ENDPOINT, like.toByteArray());
    }

    private static byte[] stringField(int field, String value) {
        com.viitube.proxy.proto.ProtoWriter writer = new com.viitube.proxy.proto.ProtoWriter();
        writer.writeString(field, value);
        return writer.toByteArray();
    }

    /** VL... playlist page. */
    static byte[] playlist(String playlistId, PlaylistEndpoint.Playlist playlist) {
        VideoListProto.Root root = browseRoot();
        int total = Math.max(playlist.total, playlist.videos.size());
        String count = total + " videos";
        VideoListProto.Root.HeaderRender.VlHeader vl = new VideoListProto.Root.HeaderRender.VlHeader()
                .setId(playlistId)
                .addName(browseRuns(playlist.title))
                .addVideoCount(browseRuns(count));
        if (!playlist.description.isEmpty()) vl.addDescription(browseRuns(playlist.description));
        vl.addOwner(browseAuthor(playlist.author, playlist.authorId))
                .addUnk11(new VideoListProto.Root.HeaderRender.VlHeader.Pb11().setInt1(1))
                .setPublic(1)
                .addNavigationData(browseNavigation(playlistId, null, null))
                .addInlineProperty(browseRuns(count));
        addPlaylistButtons(vl, playlistId, playlist);
        VideoListProto.Root.HeaderRender header = new VideoListProto.Root.HeaderRender().addPlaylistHeader(vl);

        VideoListProto.PlaylistData data = new VideoListProto.PlaylistData().setId(playlistId);
        for (int index = 0; index < playlist.videos.size(); index++) {
            InnertubeEndpoint.Video video = playlist.videos.get(index);
            VideoListProto.PlaylistData.PlaylistVideo.Contents contents =
                    new VideoListProto.PlaylistData.PlaylistVideo.Contents()
                            .setId(video.id)
                            .addTitle(browseRuns(video.title))
                            .addIndex(browseRuns(Integer.toString(index + 1)))
                            .setThumbnail(browseThumbnails(hqThumbnail(video.id), 480, 360))
                            .setOwner(browseAuthor(video.channel, video.channelId))
                            .addLength(browseRuns(lengthText(video.duration)))
                            .addEndpoint(new VideoListProto.PlaylistData.PlaylistVideo.Contents.EndpointData()
                                    .addContent(new VideoListProto.PlaylistData.PlaylistVideo.Contents
                                            .EndpointData.EndpointDataContents()
                                            .setId(video.id).setPlaylistId(playlistId)
                                            // The place in the queue the app asks /next for.
                                            .setIndex(index)));
            contents.setRawMenu(videoMenu(video.id, video.title));
            data.addVideo(new VideoListProto.PlaylistData.PlaylistVideo().addContent(contents));
        }
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData content = tabContent();
        content.addPlaylist(data);
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs =
                new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer()
                        .addTab(tab("Playlist", playlist.title, true, 0, content));
        return finishBrowse(root, tabs, header);
    }

    // ------------------------------------------------------------------ search (android_search)

    private static AndroidSearchProto.TextRuns searchRuns(String text) {
        return new AndroidSearchProto.TextRuns().addRun(new AndroidSearchProto.TextRuns.TextRun().setText(text));
    }

    private static AndroidSearchProto.Thumbnails searchThumbnails(String url, int width, int height) {
        return new AndroidSearchProto.Thumbnails().addThumb(new AndroidSearchProto.Thumbnails.Thumbnail()
                .setUrl(url).setWidth(width).setHeight(height));
    }

    private static AndroidSearchProto.AuthorData searchAuthor(String name, String channelId) {
        AndroidSearchProto.AuthorData.AuthorDataContent content = new AndroidSearchProto.AuthorData.AuthorDataContent()
                .setAuthorDisplayName(name);
        if (channelId != null && !channelId.isEmpty()) {
            content.setNavigation(new AndroidSearchProto.BrowseNavigation().addData(
                    new AndroidSearchProto.BrowseNavigation.BrowseData()
                            .setBrowseId(channelId).setCanonicalBaseUrl("/channel/" + channelId)));
        }
        return new AndroidSearchProto.AuthorData().setAc(content);
    }

    static AndroidSearchProto.CompactVideoRenderer searchVideo(InnertubeEndpoint.Video video, long now) {
        long views = parseCount(video.views);
        AndroidSearchProto.AuthorData author = searchAuthor(video.channel, video.channelId);
        return new AndroidSearchProto.CompactVideoRenderer()
                .setRawMenu(videoMenu(video.id, video.title))
                .setVideoId(video.id)
                .setThumblist(searchThumbnails(hqThumbnail(video.id), 480, 360))
                .setTitleData(searchRuns(video.title))
                .setPublishedTimeText(searchRuns(relativeTime(video.published, now)))
                .setViewCountText(searchRuns(fullCount(views, "view", "views")))
                .setLengthText(searchRuns(lengthText(video.duration)))
                .setShortViewCounts(searchRuns(shortCount(views, "views")))
                .setShortAuthorData(author)
                .setLongAuthorData(author)
                .setNavData(new AndroidSearchProto.NavigationData().setNavProperties(
                        new AndroidSearchProto.NavigationData.NavData().setNavId(video.id)))
                .setAuthorAvatar(searchThumbnails(DEFAULT_AVATAR, 88, 88));
    }

    /** The channel cards YouTube mixes into the results. */
    private static AndroidSearchProto.ChannelRenderer searchChannel(InnertubeEndpoint.SearchChannel channel) {
        AndroidSearchProto.ChannelRenderer renderer = new AndroidSearchProto.ChannelRenderer()
                .setId(channel.id)
                .setName(searchRuns(channel.name))
                .setAvatar(searchThumbnails(avatarOrDefault(channel.avatar), 88, 88))
                .setNavigation(new AndroidSearchProto.BrowseNavigation().addData(
                        new AndroidSearchProto.BrowseNavigation.BrowseData()
                                .setBrowseId(channel.id)
                                .setCanonicalBaseUrl("/channel/" + channel.id)));
        String subscribers = subscriberText(channel.subscribers);
        if (isClient143853()) {
            String counts = subscribers;
            if (!channel.videos.isEmpty()) {
                String videos = channel.videos.matches("[0-9][0-9, .]*")
                        ? videoCount(channel.videos) : channel.videos;
                counts += (counts.isEmpty() ? "" : " · ") + videos;
            }
            if (!counts.isEmpty()) renderer.setSubCount(searchRuns(counts));
            boolean own = YouTubeAuth.signedIn() && channel.id.equals(YouTubeAuth.ownChannel());
            if (!own) {
                renderer.setSubscribeButton(browseSubscribeButton(channel.id, "search-subscribe").toByteArray());
            }
            renderer.setSearchMenu(shareMenu("https://www.youtube.com/channel/" + channel.id));
        } else {
            if (!subscribers.isEmpty()) renderer.setSubCount(searchRuns(subscribers));
            if (!channel.handle.isEmpty()) renderer.setHandle(searchRuns(channel.handle));
            renderer.setMenu(searchThumbnails(avatarOrDefault(channel.avatar), 176, 176).toByteArray());
        }
        return renderer;
    }

    private static VideoListProto.SubscribeButtonData browseSubscribeButton(String channelId, String identifier) {
        VideoListProto.SubscribeButtonData.SubContents subscribe =
                new VideoListProto.SubscribeButtonData.SubContents()
                        .setChannelId(channelId)
                        .setInt3(YouTubeAuth.signedIn() && AccountActions.isSubscribed(channelId) ? 1 : 0)
                        .setInt4(1).setInt6(0).setInt8(0)
                        .addSubscribeButton(browseRunsBold("SUBSCRIBE"))
                        .addSubscribedLabel(browseRunsBold("SUBSCRIBED"))
                        .addSubscribeLabel(browseRunsBold("SUBSCRIBE"))
                        .addUnsubscribeLabel(browseRunsBold("UNSUBSCRIBE"))
                        .addAction(new VideoListProto.SubscribeButtonData.SubContents.SubAction().addSubscr1(
                                new VideoListProto.SubscribeButtonData.SubContents.SubAction.Sub1()
                                        .setId(channelId).setParams("b")))
                        .addAction(new VideoListProto.SubscribeButtonData.SubContents.SubAction().addSubscr2(
                                new VideoListProto.SubscribeButtonData.SubContents.SubAction.Sub2()
                                        .setId(channelId).setParams("c")))
                        .setIdentifier(identifier);
        channelNotificationBell(subscribe);
        return new VideoListProto.SubscribeButtonData().addContent(subscribe);
    }

    /** The playlist cards; tapping one opens the playlist with browse VL<id>. */
    private static AndroidSearchProto.PlaylistRenderer searchPlaylist(InnertubeEndpoint.SearchPlaylist playlist) {
        String thumbnail = !playlist.firstVideoId.isEmpty() ? hqThumbnail(playlist.firstVideoId)
                : !playlist.thumbnail.isEmpty() ? playlist.thumbnail : DEFAULT_AVATAR;
        AndroidSearchProto.AuthorData owner = searchAuthor(playlist.author, playlist.authorId);
        AndroidSearchProto.PlaylistRenderer renderer = new AndroidSearchProto.PlaylistRenderer()
                .setId(playlist.id)
                .setPlaylistName(searchRuns(playlist.title))
                .setThumbnail(searchThumbnails(thumbnail, 480, 360))
                .setSeparatedThumbnail(searchThumbnails(thumbnail, 480, 360))
                .setShortOwner(owner)
                .setLongOwner(owner)
                .setPlaylistBrowse(new AndroidSearchProto.BrowseNavigation().addData(
                        new AndroidSearchProto.BrowseNavigation.BrowseData().setBrowseId("VL" + playlist.id)))
                .setWebUrl("https://www.youtube.com/playlist?list=" + playlist.id);
        if (!playlist.count.isEmpty()) {
            String count = playlist.count + " videos";
            renderer.setVideoCount(searchRuns(count))
                    .setVideoCount2(searchRuns(count))
                    .setBareVideoCount(searchRuns(playlist.count));
        }
        return renderer;
    }

    private static AndroidSearchProto.Continuations searchContinuations(String token) {
        return new AndroidSearchProto.Continuations().addNext(
                new AndroidSearchProto.Continuations.NextContinuationData().setToken(token));
    }

    private static AndroidSearchProto.Root.Contents.SearchResults.SearchResultsContents
            .ItemSectionRender.ItemSectionRenderContents searchItem() {
        return new AndroidSearchProto.Root.Contents.SearchResults.SearchResultsContents
                .ItemSectionRender.ItemSectionRenderContents();
    }

    private static byte[] searchLatestShelf(InnertubeEndpoint.SearchChannel channel, long now) {
        com.viitube.proxy.proto.ProtoWriter list = new com.viitube.proxy.proto.ProtoWriter();
        for (int i = 0; i < channel.latest.size() && i < SHELF_MAX; i++) {
            list.writeBytes(1, rawField(SHELF_VIDEO, shelfVideo(channel.latest.get(i), now, true)));
        }
        list.writeUInt32(6, 2);
        com.viitube.proxy.proto.ProtoWriter content = new com.viitube.proxy.proto.ProtoWriter();
        content.writeBytes(5, rawField(VERTICAL_LIST, list.toByteArray()));
        return new VideoListProto.ShelfRenderer()
                .setHeader(new VideoListProto.ShelfRenderer.ShelfHeader().addContent(
                        new VideoListProto.ShelfRenderer.ShelfHeader.Contents()
                                .setShelfName(tr("Latest from") + " " + channel.name)))
                .setRaw(content.toByteArray()).toByteArray();
    }

    /**
     * One page of results: the channels and playlists YouTube found first, then the videos. The
     * token is what the app sends back when the last result is on screen; it is empty on the
     * last page, which ends the list.
     */
    static byte[] search(List<InnertubeEndpoint.Video> videos,
                         List<InnertubeEndpoint.SearchChannel> channels,
                         List<InnertubeEndpoint.SearchPlaylist> playlists,
                         long now, String continuationToken) {
        AndroidSearchProto.Root.Contents.SearchResults results = searchResults(videos, channels,
                playlists, now, continuationToken);
        return new AndroidSearchProto.Root().addContent(new AndroidSearchProto.Root.Contents()
                .addResultsContainer(results)).toByteArray();
    }

    /** The same page as an answer to a continuation request, which the app appends to the list. */
    static byte[] searchContinuation(List<InnertubeEndpoint.Video> videos, long now,
                                     String continuationToken) {
        AndroidSearchProto.Root.Contents.SearchResults results = searchResults(videos,
                new java.util.ArrayList<InnertubeEndpoint.SearchChannel>(),
                new java.util.ArrayList<InnertubeEndpoint.SearchPlaylist>(), now, continuationToken);
        return new AndroidSearchProto.Root().setContinuation(
                new AndroidSearchProto.Root.ContinuationContents().addSectionListContinuation(results))
                .toByteArray();
    }

    private static AndroidSearchProto.Root.Contents.SearchResults searchResults(
            List<InnertubeEndpoint.Video> videos,
            List<InnertubeEndpoint.SearchChannel> channels,
            List<InnertubeEndpoint.SearchPlaylist> playlists,
            long now, String continuationToken) {
        AndroidSearchProto.Root.Contents.SearchResults results =
                new AndroidSearchProto.Root.Contents.SearchResults();
        AndroidSearchProto.Root.Contents.SearchResults.SearchResultsContents.ItemSectionRender section =
                new AndroidSearchProto.Root.Contents.SearchResults.SearchResultsContents.ItemSectionRender();
        for (InnertubeEndpoint.SearchChannel channel : channels) {
            section.addContent(searchItem().addChannel(searchChannel(channel)));
            if (isClient143853() && !channel.latest.isEmpty()) {
                results.addContent(new AndroidSearchProto.Root.Contents.SearchResults.SearchResultsContents()
                        .addSection(section));
                results.addContent(new AndroidSearchProto.Root.Contents.SearchResults.SearchResultsContents()
                        .setShelf(searchLatestShelf(channel, now)));
                section = new AndroidSearchProto.Root.Contents.SearchResults.SearchResultsContents.ItemSectionRender();
            }
        }
        for (InnertubeEndpoint.SearchPlaylist playlist : playlists) {
            section.addContent(searchItem().addPlaylist(searchPlaylist(playlist)));
        }
        for (InnertubeEndpoint.Video video : videos) {
            section.addContent(searchItem().addVideo(searchVideo(video, now)));
        }
        if (section.getContentCount() > 0 || results.getContentCount() == 0) {
            results.addContent(new AndroidSearchProto.Root.Contents.SearchResults.SearchResultsContents()
                    .addSection(section));
        }
        if (continuationToken != null && !continuationToken.isEmpty()) {
            results.addContinuation(searchContinuations(continuationToken));
        }
        return results;
    }

    // ------------------------------------------------------------------ next (android_full_next)

    /** Addresses in a description: full links, "www." ones and bare "site.tld/path" ones. */
    private static final java.util.regex.Pattern LINK = java.util.regex.Pattern.compile(
            "(?i)\\b(?:https?://|www\\.)[^\\s<>\"]+|\\b[a-z0-9][a-z0-9.-]*\\.[a-z]{2,6}/[^\\s<>\"]*");
    private static final java.util.regex.Pattern HASHTAG = java.util.regex.Pattern.compile(
            "(?<![\\p{L}\\p{M}\\p{N}_#])#[\\p{L}\\p{M}\\p{N}_]+");
    private static final int HASHTAG_BLUE = 0xff065fd4;

    /** A text cut into {piece, address} pairs; the address is null for plain text. */
    private static List<String[]> linkPieces(String text) {
        List<String[]> pieces = new java.util.ArrayList<String[]>();
        if (text == null) return pieces;
        java.util.regex.Matcher matcher = LINK.matcher(text);
        int last = 0;
        while (matcher.find()) {
            String link = matcher.group();
            // A sentence's full stop or a closing bracket after an address is not part of it.
            int end = link.length();
            while (end > 0 && ".,;:!?)]}'\"".indexOf(link.charAt(end - 1)) >= 0) end--;
            if (end == 0) continue;
            link = link.substring(0, end);
            int start = matcher.start();
            if (start > last) pieces.add(new String[]{text.substring(last, start), null});
            String url = link.toLowerCase(Locale.US).startsWith("http") ? link : "https://" + link;
            pieces.add(new String[]{link, url});
            last = start + link.length();
        }
        if (last < text.length() || pieces.isEmpty()) pieces.add(new String[]{text.substring(last), null});
        return pieces;
    }

    /**
     * A description as runs, with every address in it a run that opens the address when tapped
     * (urlEndpoint), the way YouTube's own descriptions are clickable.
     */
    private static AndroidFullNextProto.TextRuns linkedRuns(String text) {
        AndroidFullNextProto.TextRuns runs = new AndroidFullNextProto.TextRuns();
        for (String[] piece : linkPieces(text)) {
            AndroidFullNextProto.TextRuns.TextRun run = new AndroidFullNextProto.TextRuns.TextRun().setText(piece[0]);
            if (piece[1] != null) run.setNavigation(new AndroidFullNextProto.NavigationData().setUrl(piece[1]));
            runs.addRun(run);
        }
        return runs;
    }

    private static List<String> descriptionHashtags(String text) {
        List<String> tags = new java.util.ArrayList<String>();
        java.util.Set<String> seen = new java.util.HashSet<String>();
        for (String[] piece : linkPieces(text)) {
            if (piece[1] != null) continue;
            java.util.regex.Matcher matcher = HASHTAG.matcher(piece[0]);
            while (matcher.find()) {
                String tag = matcher.group();
                if (seen.add(tag.toLowerCase(Locale.US))) tags.add(tag);
            }
        }
        return tags;
    }

    private static void addHashtagRuns(AndroidFullNextProto.TextRuns runs, String text) {
        for (String[] piece : linkPieces(text)) {
            if (piece[1] != null) {
                runs.addRun(new AndroidFullNextProto.TextRuns.TextRun().setText(piece[0])
                        .setNavigation(new AndroidFullNextProto.NavigationData().setUrl(piece[1])));
                continue;
            }
            java.util.regex.Matcher matcher = HASHTAG.matcher(piece[0]);
            int last = 0;
            while (matcher.find()) {
                if (matcher.start() > last) {
                    runs.addRun(new AndroidFullNextProto.TextRuns.TextRun()
                            .setText(piece[0].substring(last, matcher.start())));
                }
                String tag = matcher.group();
                runs.addRun(new AndroidFullNextProto.TextRuns.TextRun().setText(tag)
                        .setColor(HASHTAG_BLUE)
                        .setNavigation(new AndroidFullNextProto.NavigationData().setSearchQuery(tag)));
                last = matcher.end();
            }
            if (last < piece[0].length()) {
                runs.addRun(new AndroidFullNextProto.TextRuns.TextRun().setText(piece[0].substring(last)));
            }
        }
    }

    private static byte[] watchHashtagBadge(String title, String description) {
        if (!isClient143853() || !descriptionHashtags(title).isEmpty()) return null;
        List<String> tags = descriptionHashtags(description);
        if (tags.isEmpty()) return null;
        AndroidFullNextProto.TextRuns runs = new AndroidFullNextProto.TextRuns();
        for (int i = 0; i < tags.size() && i < 3; i++) {
            if (i != 0) runs.addRun(new AndroidFullNextProto.TextRuns.TextRun().setText(" "));
            addHashtagRuns(runs, tags.get(i));
        }
        com.viitube.proxy.proto.ProtoWriter badge = new com.viitube.proxy.proto.ProtoWriter();
        badge.writeMessage(2, runs);
        return rawField(104416691, badge.toByteArray());
    }

    private static AndroidFullNextProto.TextRuns watchDescription(String description) {
        if (!isClient143853()) return linkedRuns(description);
        AndroidFullNextProto.TextRuns runs = new AndroidFullNextProto.TextRuns();
        addHashtagRuns(runs, description);
        return runs;
    }

    private static String descriptionWithPublishedDate(String description, String published) {
        String body = description == null ? "" : description;
        if (published == null || published.isEmpty()) return body;
        return body.isEmpty() ? published : published + "\n\n" + body;
    }

    /** The same for the browse answers (a channel's About description). */
    private static VideoListProto.TextRuns linkedBrowseRuns(String text) {
        VideoListProto.TextRuns runs = new VideoListProto.TextRuns();
        for (String[] piece : linkPieces(text)) {
            VideoListProto.TextRuns.TextRun run = new VideoListProto.TextRuns.TextRun().setText(piece[0]);
            if (piece[1] != null) run.setNavigation(new AndroidFullNextProto.NavigationData().setUrl(piece[1]));
            runs.addRun(run);
        }
        return runs;
    }

    private static AndroidFullNextProto.TextRuns nextRunsBold(String text) {
        return new AndroidFullNextProto.TextRuns().addRun(
                new AndroidFullNextProto.TextRuns.TextRun().setText(text).setBold(1));
    }

    private static AndroidFullNextProto.TextRuns nextRuns(String text) {
        return new AndroidFullNextProto.TextRuns().addRun(new AndroidFullNextProto.TextRuns.TextRun().setText(text));
    }

    private static AndroidFullNextProto.Thumbnails nextThumbnails(String url, int width, int height) {
        return new AndroidFullNextProto.Thumbnails().addThumb(new AndroidFullNextProto.Thumbnails.Thumbnail()
                .setUrl(url).setWidth(width).setHeight(height));
    }

    private static AndroidFullNextProto.BrowseNavigation nextChannelNavigation(String channelId) {
        return new AndroidFullNextProto.BrowseNavigation().addData(
                new AndroidFullNextProto.BrowseNavigation.BrowseData()
                        .setBrowseId(channelId).setCanonicalBaseUrl("/channel/" + channelId));
    }

    /** Compact recommendation card on the watch page; publish time is omitted intentionally. */
    static AndroidFullNextProto.CompactVideoRenderer nextVideo(InnertubeEndpoint.Video video) {
        long views = parseCount(video.views);
        AndroidFullNextProto.AuthorData.AuthorDataContent content =
                new AndroidFullNextProto.AuthorData.AuthorDataContent().setAuthorDisplayName(video.channel);
        if (!video.channelId.isEmpty()) content.setNavigation(nextChannelNavigation(video.channelId));
        AndroidFullNextProto.AuthorData author = new AndroidFullNextProto.AuthorData().setAc(content);
        return new AndroidFullNextProto.CompactVideoRenderer()
                .setRawMenu(videoMenu(video.id, video.title))
                .setVideoId(video.id)
                .setThumblist(nextThumbnails(hqThumbnail(video.id), 480, 360))
                .setTitleData(nextRuns(video.title))
                .setViewCountText(nextRuns(fullCount(views, "view", "views")))
                .setLengthText(nextRuns(lengthText(video.duration)))
                .setShortViewCounts(nextRuns(shortCount(views, "views")))
                .setShortAuthorData(author)
                .setLongAuthorData(author)
                .setNavData(new AndroidFullNextProto.NavigationData().setNavProperties(
                        new AndroidFullNextProto.NavigationData.NavData().setNavId(video.id)))
                .setAuthorAvatar(nextThumbnails(DEFAULT_AVATAR, 88, 88));
    }

    /** The playlist a video is being played as part of, as the queue of the watch page. */
    static final class Queue {
        String playlistId = "";
        String title = "";
        /** Whose playlist it is, for the line under its name. */
        String author = "";
        /** Which entry is playing, counted from zero. */
        int index;
        int total;
        final List<InnertubeEndpoint.Video> videos = new java.util.ArrayList<InnertubeEndpoint.Video>();

        /** The entry after the one playing, which is what autoplay moves on to. */
        int next() {
            return index + 1 < videos.size() ? index + 1 : -1;
        }
    }

    /**
     * A watch endpoint. With a playlist it also carries which entry of it this is, so the app
     * asks /next for the same queue again and keeps playing down the list.
     */
    private static AndroidFullNextProto.WatchNavigation watchNavigation(String videoId,
                                                                       String playlistId, int index) {
        AndroidFullNextProto.WatchNavigation.WatchData data =
                new AndroidFullNextProto.WatchNavigation.WatchData().setVideoId(videoId);
        if (playlistId != null && !playlistId.isEmpty()) {
            data.setPlaylistId(playlistId).setIndex(index);
        }
        return new AndroidFullNextProto.WatchNavigation().setWatchProperties(data);
    }

    /** The queue of the playlist: the app plays its way down this list on its own. */
    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.PlaylistPanel
            playlistPanel(Queue queue, long now) {
        AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.PlaylistPanel
                .PlaylistPanelRenderer panel = new AndroidFullNextProto.Root.Contents
                .SingleColumnWatchNextResults.PlaylistPanel.PlaylistPanelRenderer()
                        .setTitle(queue.title)
                        .setPlaylistId(queue.playlistId)
                        .setCurrentIndex(queue.index)
                        .setTotalVideos(Math.max(queue.total, queue.videos.size()));
        Integer major = CLIENT_VERSION.get();
        if (major != null && major >= 14) {
            String shareUrl = "https://www.youtube.com/playlist?list=" + queue.playlistId;
            panel.setShareUrl(shareUrl).setRawMenu(shareMenu(shareUrl));
        }
        int total = Math.max(queue.total, queue.videos.size());
        String byline = total + (total == 1 ? " video" : " videos")
                + (queue.author.isEmpty() ? "" : " \u00b7 " + queue.author);
        panel.setShortByline(nextRuns(byline)).setLongByline(nextRuns(byline));
        // The line under the title is "<18> \u00b7 <7>": the count, then the owner (7 held the
        // title before, so the line repeated the playlist's name instead of saying who made it).
        panel.setOwnerByline(nextRuns(total + (total == 1 ? " video" : " videos")));
        if (!queue.author.isEmpty()) panel.setTitleText(nextRuns(queue.author));
        for (int i = 0; i < queue.videos.size(); i++) {
            InnertubeEndpoint.Video video = queue.videos.get(i);
            AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.PlaylistPanel
                    .PlaylistPanelRenderer.Items.PlaylistPanelVideoRenderer entry =
                    new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.PlaylistPanel
                            .PlaylistPanelRenderer.Items.PlaylistPanelVideoRenderer()
                            .setVideoId(video.id)
                            .setTitle(nextRuns(video.title))
                            .setThumbnail(nextThumbnails(hqThumbnail(video.id), 480, 360))
                            .setByline(nextRuns(lengthText(video.duration)))
                            .setRawMenu(videoMenu(video.id, video.title))
                            .setNavData(watchNavigation(video.id, queue.playlistId, i));
            if (i == queue.index) entry.setSelected(1);
            panel.addItem(new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                    .PlaylistPanel.PlaylistPanelRenderer.Items().addVideo(entry));
        }
        return new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.PlaylistPanel()
                .addPanel(panel);
    }

    /**
     * What the app plays when this video ends. The set it reads is the one whose mode is 1: the
     * endpoint in field 2 for AUTOPLAY, in field 3 for the next button, and the one wrapped in
     * field 5 for AUTONAV, which is the move the app makes by itself.
     */
    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay
            autoplaySet(String videoId, boolean countdown) {
        // The next button steps to the video that would autoplay (the first related one), so the
        // forward arrow beside play is there on every video, not only inside a list - which is how
        // YouTube drew it. There is nothing before a video outside a list, so no previous button.
        AndroidFullNextProto.WatchNavigation target = watchNavigation(videoId, "", 0);
        AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay.AutoplayRenderer
                .AutoplaySet set = newSet().setNextButtonVideo(target).setAutonavVideo(autonav(target));
        if (!countdown) set.setAutoplayVideo(target);
        return autoplay(set);
    }

    /** The playlist being played: what comes next, and the buttons that step through it. */
    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay
            queueSet(Queue queue) {
        AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay.AutoplayRenderer
                .AutoplaySet set = newSet();
        if (queue.next() >= 0) {
            AndroidFullNextProto.WatchNavigation next = watchNavigation(
                    queue.videos.get(queue.next()).id, queue.playlistId, queue.next());
            set.setAutoplayVideo(next).setNextButtonVideo(next).setAutonavVideo(autonav(next));
        }
        if (queue.index > 0) {
            set.setPreviousButtonVideo(watchNavigation(queue.videos.get(queue.index - 1).id,
                    queue.playlistId, queue.index - 1));
        }
        AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay autoplay = autoplay(set);
        // The shuffle and repeat buttons of the playlist panel are shown for the modes the
        // answer has a set for (jad mode 2 SHUFFLE, 3 LOOP), each with the video it moves to.
        int size = queue.videos.size();
        if (size > 1) {
            int random = (queue.index + 1 + new java.util.Random().nextInt(size - 1)) % size;
            AndroidFullNextProto.WatchNavigation shuffled =
                    watchNavigation(queue.videos.get(random).id, queue.playlistId, random);
            int after = (queue.index + 1) % size;
            int before = (queue.index - 1 + size) % size;
            AndroidFullNextProto.WatchNavigation looped =
                    watchNavigation(queue.videos.get(after).id, queue.playlistId, after);
            autoplay.getAutoplay(0)
                    .addSet(newSet().setMode(SET_SHUFFLE).setAutoplayVideo(shuffled)
                            .setNextButtonVideo(shuffled).setAutonavVideo(autonav(shuffled)))
                    .addSet(newSet().setMode(SET_LOOP).setAutoplayVideo(looped)
                            .setNextButtonVideo(looped).setAutonavVideo(autonav(looped))
                            .setPreviousButtonVideo(watchNavigation(queue.videos.get(before).id,
                                    queue.playlistId, before)));
        }
        return autoplay;
    }

    private static final int SET_SHUFFLE = 2;
    private static final int SET_LOOP = 3;

    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay
            .AutoplayRenderer.AutoplaySet newSet() {
        return new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                .Autoplay.AutoplayRenderer.AutoplaySet().setMode(1);
    }

    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay
            .AutoplayRenderer.AutoplaySet.Autonav autonav(AndroidFullNextProto.WatchNavigation target) {
        return new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay
                .AutoplayRenderer.AutoplaySet.Autonav()
                        .addVideo(new AndroidFullNextProto.Root.Contents
                                .SingleColumnWatchNextResults.Autoplay.AutoplayRenderer
                                .AutoplaySet.Autonav.AutonavVideo().setNavData(target));
    }

    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay
            autoplay(AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay
                    .AutoplayRenderer.AutoplaySet set) {
        return new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay()
                .addAutoplay(new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                        .Autoplay.AutoplayRenderer().addSet(set).setCountDownSecs(8));
    }

    /**
     * "Up next" with the Autoplay switch on its right, as the header above the related videos.
     * The switch itself is the app's own: it draws a toggleButtonRenderer as a Switch and reads
     * and writes its autonav setting with it, so only the name of the switch is sent.
     */
    /**
     * The line the comments start with, which is what sets them apart from the related videos
     * above them. It belongs to the section itself (itemSectionHeaderRenderer), so it stays with
     * the comments however the list is scrolled.
     */
    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
            .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer.Header
            commentsTitleHeader() {
        return new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer
                .Header().addSectionHeader(new AndroidFullNextProto.Root.Contents
                        .SingleColumnWatchNextResults.SingleColumnWatchNextResultsContents.Results
                        .ResultsContents.ItemSectionRenderer.Header.ItemSectionHeaderRenderer()
                                .setTitle(nextRuns(tr("Comments"))));
    }

    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
            .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer.Header
            commentsHeader(String videoId, boolean newest) {
        return new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer
                .Header().setRaw(commentsHeaderRenderer(videoId, newest));
    }

    /**
     * The comments' header with its sort menu: commentsHeaderRenderer acfr (ext 105977417 of the
     * section header union) {title = 1, sortMenu = 3 (union acfh {sortFilterSubMenuRenderer
     * afkc 76818770})}. The menu's items (afkb) carry reloadContinuationData (field 3, union afkd
     * {60487319: afad {continuation = 1}}): choosing one makes the app ask /next with that token
     * and replace the comments with the answer (commentsReload).
     */
    private static byte[] commentsHeaderRenderer(String videoId, boolean newest) {
        com.viitube.proxy.proto.ProtoWriter menu = new com.viitube.proxy.proto.ProtoWriter();   // afkc
        String[] labels = {tr("Top comments"), tr("Newest first")};
        for (int i = 0; i < 2; i++) {
            com.viitube.proxy.proto.ProtoWriter reload = new com.viitube.proxy.proto.ProtoWriter(); // afad
            reload.writeString(1, YoutubeiEndpoint.commentsSortToken(videoId, i == 1));
            com.viitube.proxy.proto.ProtoWriter item = new com.viitube.proxy.proto.ProtoWriter();   // afkb
            item.writeString(1, labels[i]);
            if ((i == 1) == newest) item.writeBool(2, true);
            item.writeBytes(3, rawField(60487319, reload.toByteArray()));
            menu.writeBytes(1, item.toByteArray());
        }
        menu.writeString(2, tr("Sort by"));
        com.viitube.proxy.proto.ProtoWriter header = new com.viitube.proxy.proto.ProtoWriter();     // acfr
        header.writeBytes(1, formattedBytes(tr("Comments")));
        // The heading the app draws: title = 10, the count beside it = 11.
        header.writeBytes(10, formattedBytes(tr("Comments")));
        String count = InnertubeEndpoint.commentsCount(videoId);
        if (!count.isEmpty()) header.writeBytes(11, formattedBytes(count));
        if (YouTubeAuth.signedIn()) {
            // "Add a public comment..." with the account's picture: createRenderer = 2 (union
            // aceq {commentSimpleboxRenderer acfi 93764576 {picture = 3, placeholder = 4}}).
            String photo = YouTubeAuth.accountPhoto();
            com.viitube.proxy.proto.ProtoWriter box = new com.viitube.proxy.proto.ProtoWriter();  // acfi
            box.writeBytes(3, browseThumbnails(avatarOrDefault(photo), 88, 88).toByteArray());
            box.writeBytes(4, formattedBytes(tr("Add a public comment...")));
            if (isClient143853()) {
                String params = CommentActions.remember("comment/create_comment",
                        InnertubeEndpoint.createCommentParams(videoId), videoId);
                addCommentSubmit(box, 68212148, params);
            }
            header.writeBytes(2, rawField(93764576, box.toByteArray()));
        }
        header.writeBytes(3, rawField(76818770, menu.toByteArray()));
        return rawField(105977417, header.toByteArray());
    }

    private static AndroidFullNextProto.ShelfRenderer relatedShelf(
            List<InnertubeEndpoint.Video> related) {
        AndroidFullNextProto.ShelfRenderer.Contents.ShelfContents items =
                new AndroidFullNextProto.ShelfRenderer.Contents.ShelfContents();
        for (InnertubeEndpoint.Video video : related) {
            items.addItem(new AndroidFullNextProto.ShelfRenderer.Contents.ShelfContents.Items()
                    .addVideo(nextVideo(video)));
        }
        return new AndroidFullNextProto.ShelfRenderer()
                .setTitle(nextRuns(tr("Up next")))
                .setContent(new AndroidFullNextProto.ShelfRenderer.Contents().setShelfContent(
                        items.setCollapsedItemCount(related.size())))
                .setAutoplayToggle(new AndroidFullNextProto.ShelfRenderer.Toggle().addButton(
                        new AndroidFullNextProto.ToggleButtonRenderer()
                                .setDefaultText(nextRuns(tr("Autoplay")))
                                .setToggledText(nextRuns(tr("Autoplay")))));
    }

    /** The watch page accepts related chips only as the header of a horizontal shelf. */
    private static void addWatchFilterChips(
            AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                    .SingleColumnWatchNextResultsContents.Results results, String channelName) {
        if (!isClient143853()) return;
        List<String> labels = new java.util.ArrayList<String>();
        labels.add(tr("All"));
        labels.add(tr("Related"));
        if (channelName != null && !channelName.trim().isEmpty()) {
            labels.add(tr("From") + " " + channelName);
        }
        labels.add(tr("Recently uploaded"));
        com.viitube.proxy.proto.ProtoWriter cloud = new com.viitube.proxy.proto.ProtoWriter();
        for (int i = 0; i < labels.size(); i++) {
            com.viitube.proxy.proto.ProtoWriter chip = new com.viitube.proxy.proto.ProtoWriter();
            chip.writeBytes(2, formattedBytes(labels.get(i)));
            if (i == 0) chip.writeBool(9, true);
            cloud.writeBytes(1, rawField(91394224, chip.toByteArray()));
        }
        com.viitube.proxy.proto.ProtoWriter relatedCloud = new com.viitube.proxy.proto.ProtoWriter();
        relatedCloud.writeBytes(1, rawField(90823135, cloud.toByteArray()));
        com.viitube.proxy.proto.ProtoWriter shelf = new com.viitube.proxy.proto.ProtoWriter();
        shelf.writeBytes(5, rawField(51431404, new byte[0]));
        shelf.writeBool(23, true);
        shelf.writeBytes(39, rawField(188360221, relatedCloud.toByteArray()));
        results.addContent(listEntry().setRaw(rawField(51845067, shelf.toByteArray())));
    }

    /**
     * The watch page: video metadata, channel with subscribe button, related videos. Apps from
     * version 12 get the metadata as slimVideoMetadataRenderer: they still parse
     * videoMetadataRenderer but have no view for it, so with the older message their watch page
     * stayed empty above the related videos.
     */
    static byte[] next(InnertubeEndpoint.WatchPage page, long now, int clientMajorVersion,
                       String relatedToken, String commentsToken,
                       List<InnertubeEndpoint.Comment> comments, boolean plusComments,
                       Queue queue, boolean inPlaylist, String highlightedId, boolean commentsDisabled) {
        InnertubeEndpoint.Video video = page.video;
        String channelId = video.channelId;
        long views = parseCount(video.views);
        long likes = parseCount(video.likes);
        String published = publishedOn(video.published, page.dateText);

        AndroidFullNextProto.VideoMetadataRenderer metadata = new AndroidFullNextProto.VideoMetadataRenderer()
                .setTitle(nextRuns(video.title))
                .setViewCount(nextRuns(fullCount(views, "view", "views")))
                .setDescription(linkedRuns(descriptionWithPublishedDate(video.description, published)))
                .setVideoId(video.id)
                .setShortViewCount(nextRuns(shortCount(views, "views")))
                .setAllowRatings(1)
                .setIsLimitedState(0)
                .addPb13(new AndroidFullNextProto.VideoMetadataRenderer.PbVarious13().addPb(
                        new AndroidFullNextProto.VideoMetadataRenderer.PbVarious13.PbVarious()
                                .setVideoId(nextRuns(video.id))
                                .addCount1(new AndroidFullNextProto.SimpleText().setText(likes + " likes"))
                                .setInt2(2)
                                .setInt3((int) Math.min(likes, Integer.MAX_VALUE))
                                .setInt7((int) Math.min(parseCount(video.dislikes), Integer.MAX_VALUE))
                                .setInt13(1)
                                .setInt23(0)));

        AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents subscribe =
                nextSubscribeButton(channelId, page.subscribers);
        AndroidFullNextProto.AuthorRendererData author = new AndroidFullNextProto.AuthorRendererData()
                .setAvatars(nextThumbnails(avatarOrDefault(page.ownerAvatar), 48, 48))
                .setName(nextRuns(video.channel))
                .setNaviData(nextChannelNavigation(channelId))
                .addSubscribeButton(new AndroidFullNextProto.AuthorRendererData.SubscribeButtonData()
                        .addContent(subscribe));
        String subscribers = subscriberText(page.subscribers);
        if (!subscribers.isEmpty()) author.setSubscribeCount(nextRuns(subscribers));

        // One entry of the list per section: the app reads each entry as a single renderer and
        // merges what arrives in one of them, so sections written together would end up as one
        // and two headers would end up as a single header.
        AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                .SingleColumnWatchNextResultsContents.Results results =
                new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                        .SingleColumnWatchNextResultsContents.Results();
        if (clientMajorVersion >= PIVOT_BAR_VERSION) {
            results.addContent(listEntry().addItemSectionRender(nextSection().addContent(
                    nextSectionContents().addSlimVideoMetadata(
                            slimMetadata(page, subscribe, now, clientMajorVersion)))));
        } else {
            results.addContent(listEntry().addItemSectionRender(nextSection()
                    .addContent(nextSectionContents().addVideoMetadata(metadata))));
            results.addContent(listEntry().addItemSectionRender(nextSection()
                    .addContent(nextSectionContents().addAuthorData(author))));
        }
        // The related videos. From version 11 they go into a shelf of the section list, which is
        // what carries "Up next" and the app's own Autoplay switch above them; the older apps
        // get the plain section they have always had.
        if (clientMajorVersion >= AUTOPLAY_SWITCH_VERSION && !page.related.isEmpty()) {
            addWatchFilterChips(results, video.channel);
            results.addContent(listEntry().addShelf(relatedShelf(page.related)));
        } else {
            results.addContent(listEntry().addItemSectionRender(relatedSection(page.related)));
        }
        // The comments come after the related videos, under a header of their own. The list of
        // related videos then ends after one page - the token of the list goes to the comments
        // instead - so scrolling to the bottom of the watch page arrives at the comments and
        // goes on through them.
        boolean sortable = clientMajorVersion >= PIVOT_BAR_VERSION;
        boolean commentsOn = plusComments || commentsDisabled || !comments.isEmpty()
                || (commentsToken != null && !commentsToken.isEmpty());
        if (plusComments) {
            // 10.x reads the comments itself from the Google+ API (PlusCommentsEndpoint) and
            // shows them where the list has a commentsEntryPoint; an empty one is enough.
            results.addContent(listEntry().setRaw(rawField(COMMENTS_ENTRY_POINT, new byte[0])));
        } else if (commentsDisabled) {
            results.addContent(listEntry().addItemSectionRender(disabledCommentsSection()));
        } else if (commentsOn) {
            AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                    .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer
                    commentSection = nextSection().setSectionHeader(sortable
                            ? commentsHeader(video.id, false) : commentsTitleHeader());
            for (InnertubeEndpoint.Comment comment : comments) {
                commentSection.addContent(nextSectionContents().addCommentThread(
                        watchCommentThread(comment, now, highlightedId)));
            }
            if (sortable && commentsToken != null && !commentsToken.isEmpty()) {
                commentSection.addCommentRequest(commentRequest(commentsToken));
            }
            results.addContent(listEntry().addItemSectionRender(commentSection));
        }
        // One token for the whole list: the comments when they are switched on - whether the
        // first ones made it into this answer or not - and more related videos otherwise. From
        // 12 on the comments carry their own token (in their section, for the sort menu).
        String listToken = !commentsOn ? relatedToken
                : sortable || plusComments ? "" : commentsToken;
        if (listToken != null && !listToken.isEmpty()) {
            results.addContinuation(nextContinuations(listToken));
        }
        AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults watchResults =
                new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults().addContent(
                        new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                                .SingleColumnWatchNextResultsContents().addResult(results));
        if (queue != null && !queue.videos.isEmpty()) {
            watchResults.setPlaylist(playlistPanel(queue, now));
        }
        // Where the app goes when the video ends. In a playlist that is the next entry of the
        // queue, and the queue is also what the buttons beside the play button step through;
        // outside one it is the first related video, played only when autoplay is switched on.
        boolean nativeCountdown = useNativeUpNext(queue, inPlaylist, page.related);
        if (queue != null) {
            watchResults.setAutoplayNext(queueSet(queue));
        } else if (!page.related.isEmpty()) {
            watchResults.setAutoplayNext(autoplaySet(page.related.get(0).id, nativeCountdown));
        }
        return new AndroidFullNextProto.Root()
                .addContent(new AndroidFullNextProto.Root.Contents().addNextResults(watchResults))
                .setNavigationEndpoint(new AndroidFullNextProto.NavigationData().setNavProperties(
                        new AndroidFullNextProto.NavigationData.NavData().setNavId(video.id)))
                .setPoverlays(new AndroidFullNextProto.Root.PlayerOverlays().setOverlay(
                        playerOverlay(video, page.related, now, nativeCountdown)
                                .setEngagement(isClient143853()
                                        ? fullscreenEngagement(page, subscribe) : null)))
                .toByteArray();
    }

    private static byte[] fullscreenEngagement(InnertubeEndpoint.WatchPage page,
            AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents subscribe) {
        InnertubeEndpoint.Video video = page.video;
        com.viitube.proxy.proto.ProtoWriter channel = new com.viitube.proxy.proto.ProtoWriter();
        channel.writeMessage(1, nextThumbnails(avatarOrDefault(page.ownerAvatar), 88, 88));
        channel.writeMessage(2, nextRuns(video.channel));
        channel.writeMessage(3, nextRuns(subscriberText(page.subscribers)));
        if (!video.channelId.isEmpty()) channel.writeMessage(4, nextChannelNavigation(video.channelId));
        channel.writeBytes(5, rawField(55419609, subscribe.toByteArray()));

        com.viitube.proxy.proto.ProtoWriter actions = new com.viitube.proxy.proto.ProtoWriter();
        actions.writeMessage(1, likeButton(video.id, true, parseCount(video.likes),
                tr("Like"), "LIKE".equals(page.likeStatus)));
        actions.writeMessage(1, likeButton(video.id, false, parseCount(video.dislikes),
                tr("Dislike"), "DISLIKE".equals(page.likeStatus)));
        actions.writeMessage(1, slimButton(ICON_SHARE, tr("Share"), shareEndpoint(video.id, video.title)));
        AndroidFullNextProto.ButtonEndpoint saveEndpoint =
                new AndroidFullNextProto.ButtonEndpoint().setAddToPlaylist(video.id);
        AndroidFullNextProto.ButtonRenderer saveButton = new AndroidFullNextProto.ButtonRenderer()
                .setText(nextRuns(tr("Save")))
                .setIcon(new AndroidFullNextProto.IconContainer().setIconType(ICON_ADDTO))
                .setNavigationEndpoint(saveEndpoint).setServiceEndpoint(saveEndpoint);
        com.viitube.proxy.proto.ProtoWriter save = new com.viitube.proxy.proto.ProtoWriter();
        save.writeBytes(1, rawField(65153809, saveButton.toByteArray()));
        save.writeMessage(2, saveEndpoint);
        actions.writeBytes(1, rawField(223882085, save.toByteArray()));

        com.viitube.proxy.proto.ProtoWriter engagement = new com.viitube.proxy.proto.ProtoWriter();
        engagement.writeMessage(1, nextRuns(video.title));
        engagement.writeBytes(5, rawField(213527322, channel.toByteArray()));
        engagement.writeBytes(6, rawField(216237820, actions.toByteArray()));
        return rawField(193948706, engagement.toByteArray());
    }

    /**
     * What the player draws over the video: the title and channel in fullscreen, and the list of
     * videos that comes up when fullscreen is swiped up and when the video ends.
     */
    private static AndroidFullNextProto.Root.PlayerOverlays.PlayerOverlaysRenderer playerOverlay(
            InnertubeEndpoint.Video video, List<InnertubeEndpoint.Video> related, long now,
            boolean nativeCountdown) {
        AndroidFullNextProto.OverlayVideoDetails details = new AndroidFullNextProto.OverlayVideoDetails()
                .setTitle(nextRuns(video.title));
        if (!video.channel.isEmpty()) details.setSubtitle(nextRuns(video.channel));
        AndroidFullNextProto.Root.PlayerOverlays.PlayerOverlaysRenderer overlay =
                new AndroidFullNextProto.Root.PlayerOverlays.PlayerOverlaysRenderer()
                        .setDetails(new AndroidFullNextProto.OverlayDetailsSlot().setDetails(details))
                        .setShowButtons(true);
        // The share arrow of the top bar: the same button and share sheet as under the video.
        AndroidFullNextProto.ButtonEndpoint share = shareEndpoint(video.id, video.title);
        overlay.setShareButton(new AndroidFullNextProto.SlimMetadataButton.SlimMetadataButtonRenderer
                .ButtonContainer().setButton(new AndroidFullNextProto.ButtonRenderer()
                        .setText(nextRuns(tr("Share")))
                        .setIcon(new AndroidFullNextProto.IconContainer().setIconType(ICON_SHARE))
                        .setServiceEndpoint(share).setNavigationEndpoint(share)));
        if (related != null && !related.isEmpty()) {
            if (nativeCountdown) overlay.setAutonav(upNextOverlay(related.get(0)));
            AndroidFullNextProto.EndScreen endScreen = new AndroidFullNextProto.EndScreen()
                    .setTitle(nextRuns(tr("Up next")));
            for (int i = 0; i < related.size() && i < 12; i++) {
                InnertubeEndpoint.Video item = related.get(i);
                long views = parseCount(item.views);
                AndroidFullNextProto.EndScreenVideo entry = new AndroidFullNextProto.EndScreenVideo()
                        .setVideoId(item.id)
                        .setThumbnail(nextThumbnails(hqThumbnail(item.id), 480, 360))
                        .setTitle(nextRuns(item.title))
                        .setByline(nextRuns(item.channel))
                        .setViews(nextRuns(shortCount(views, "views")))
                        .setLengthSeconds(InnertubeEndpoint.durationSecondsPublic(item.duration))
                        .setNavigation(new AndroidFullNextProto.NavigationData().setNavProperties(
                                new AndroidFullNextProto.NavigationData.NavData().setNavId(item.id)));
                setEndScreenDuration(entry, item.duration);
                endScreen.addResult(new AndroidFullNextProto.EndScreenItem().setVideo(entry));
            }
            overlay.setEndScreen(new AndroidFullNextProto.EndScreenSlot().setEndScreen(endScreen));
        }
        return overlay;
    }

    private static void setEndScreenDuration(AndroidFullNextProto.EndScreenVideo entry, String duration) {
        // 14.38.53 prefers field 5 over the creator byline in field 4.
        if (isClient143853()) entry.setDurationBadge(durationBadge(duration));
        else entry.setLength(nextRuns(lengthText(duration)));
    }

    private static byte[] durationBadge(String duration) {
        String text = lengthText(duration);
        if (text.isEmpty()) return null;
        return rawField(121720768, rawField(1, nextRuns(text).toByteArray()));
    }

    private static boolean useNativeUpNext(Queue queue, boolean inPlaylist,
                                           List<InnertubeEndpoint.Video> related) {
        return isClient143853() && !inPlaylist && queue == null && !related.isEmpty();
    }

    private static byte[] upNextOverlay(InnertubeEndpoint.Video video) {
        com.viitube.proxy.proto.ProtoWriter cancel = new com.viitube.proxy.proto.ProtoWriter();
        cancel.writeMessage(5, nextRuns(tr("Cancel")));
        com.viitube.proxy.proto.ProtoWriter play = new com.viitube.proxy.proto.ProtoWriter();
        play.writeMessage(5, nextRuns(tr("Play now")));
        play.writeMessage(9, watchNavigation(video.id, "", 0));
        com.viitube.proxy.proto.ProtoWriter overlay = new com.viitube.proxy.proto.ProtoWriter();
        overlay.writeMessage(1, nextRuns(tr("Up next")));
        overlay.writeMessage(2, nextRuns(video.title));
        overlay.writeMessage(3, nextRuns(video.channel));
        overlay.writeMessage(7, nextThumbnails(hqThumbnail(video.id), 480, 360));
        overlay.writeInt32(8, 8);
        overlay.writeBytes(9, rawField(65153809, cancel.toByteArray()));
        overlay.writeBytes(10, rawField(65153809, play.toByteArray()));
        byte[] badge = durationBadge(video.duration);
        if (badge != null) overlay.writeBytes(16, badge);
        return rawField(92155347, overlay.toByteArray());
    }

    /** One entry of the section list, which holds exactly one renderer. */
    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
            .SingleColumnWatchNextResultsContents.Results.ResultsContents listEntry() {
        return new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                .SingleColumnWatchNextResultsContents.Results.ResultsContents();
    }

    private static AndroidFullNextProto.Continuations nextContinuations(String token) {
        return new AndroidFullNextProto.Continuations().addNext(
                new AndroidFullNextProto.Continuations.NextContinuationData().setToken(token));
    }

    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
            .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer
            relatedSection(List<InnertubeEndpoint.Video> related) {
        AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer section =
                nextSection();
        for (InnertubeEndpoint.Video item : related) {
            section.addContent(nextSectionContents().addNextVideo(nextVideo(item)));
        }
        return section;
    }

    /** One comment, as the apps of 2015-2017 draw it, with a "View N replies" line under it. */
    private static AndroidFullNextProto.CommentThreadRenderer commentThread(
            InnertubeEndpoint.Comment comment, long now) {
        byte[] replyEndpoint = commentReplyEndpoint(comment, now);
        AndroidFullNextProto.CommentThreadRenderer thread = new AndroidFullNextProto.CommentThreadRenderer()
                .setComment(new AndroidFullNextProto.CommentThreadRenderer.CommentWrapper()
                        .setComment(commentRenderer(comment, now, replyEndpoint, false, true)));
        long replies = parseCount(comment.replyCount);
        if (replies > 0) {
            // commentRepliesRenderer acez (thread field 2, union acfd 65060753): its button
            // Field 8 is the button drawn under the comment; the 2019 client executes field 9.
            com.viitube.proxy.proto.ProtoWriter button = new com.viitube.proxy.proto.ProtoWriter(); // abxa
            button.writeBytes(5, formattedBytes(viewReplies(comment.replyCount, replies)));
            if (replyEndpoint != null) button.writeBytes(9, replyEndpoint);
            com.viitube.proxy.proto.ProtoWriter renderer = new com.viitube.proxy.proto.ProtoWriter(); // acez
            renderer.writeBytes(8, rawField(65153809, button.toByteArray()));
            thread.setRawReplies(rawField(65060753, renderer.toByteArray()));
        }
        return thread;
    }

    private static void highlightComment(AndroidFullNextProto.CommentThreadRenderer thread, boolean reply) {
        thread.getComment().getComment().addRawField(12,
                formattedBytes(tr(reply ? "Highlighted reply" : "Highlighted comment")));
    }

    private static AndroidFullNextProto.CommentThreadRenderer watchCommentThread(
            InnertubeEndpoint.Comment comment, long now, String highlightedId) {
        AndroidFullNextProto.CommentThreadRenderer thread = commentThread(comment, now);
        if (!highlightedId.isEmpty() && highlightedId.equals(comment.id)) {
            highlightComment(thread, highlightedId.indexOf('.') >= 0);
        }
        return thread;
    }

    /** "View 66 replies", "View reply"; YouTube's own count text is kept ("1.2K"). */
    private static String viewReplies(String countText, long count) {
        if (isPolish()) {
            return count == 1 ? "Wyświetl odpowiedź" : "Wyświetl " + countText + " odpowiedzi";
        }
        return count == 1 ? "View reply" : "View " + countText + " replies";
    }

    private static AndroidFullNextProto.CommentRenderer commentRenderer(
            InnertubeEndpoint.Comment comment, long now, byte[] replyEndpoint,
            boolean parent, boolean showReply) {
        AndroidFullNextProto.CommentRenderer renderer = new AndroidFullNextProto.CommentRenderer()
                .setCommentId(comment.id)
                .setAuthor(nextRuns(comment.author))
                .setContent(nextRuns(comment.text))
                .setAuthorThumbnail(nextThumbnails(avatarOrDefault(comment.avatar), 48, 48));
        if (!comment.authorId.isEmpty()) {
            renderer.setAuthorEndpoint(nextChannelNavigation(comment.authorId));
        }
        // The subtitle line under the author is field 5 (field 28 is not drawn by these apps, which
        // is why the time used to be missing). Keep the time there; the counts go on the buttons.
        String age = relativeTime(comment.published, now);
        if (!age.isEmpty()) renderer.setSecondary(nextRuns(age));
        byte[] creatorHeart = null;
        if (isClient143853()) {
            // Style 2 uses the client's default comment background instead of the grey one.
            if (parent) renderer.setBackgroundStyle(2);
            if (!showReply) renderer.setAvatarSize(2);
            com.viitube.proxy.proto.ProtoWriter layout = new com.viitube.proxy.proto.ProtoWriter();
            layout.writeInt32(1, 5);
            renderer.addRawField(59, layout.toByteArray());
            if (!comment.pinnedText.isEmpty()) {
                // Field 33 is the "pinned" badge: a badge union (126313810) holding its text (2).
                com.viitube.proxy.proto.ProtoWriter pinned = new com.viitube.proxy.proto.ProtoWriter();
                pinned.writeBytes(2, formattedBytes(comment.pinnedText));
                com.viitube.proxy.proto.ProtoWriter badge = new com.viitube.proxy.proto.ProtoWriter();
                badge.writeBytes(126313810, pinned.toByteArray());
                renderer.addRawField(33, badge.toByteArray());
            }
            if (comment.authorIsCreator || comment.authorVerified) {
                com.viitube.proxy.proto.ProtoWriter authorBadge = new com.viitube.proxy.proto.ProtoWriter();
                if (comment.authorVerified) authorBadge.writeBytes(1, iconBytes(357));
                if (comment.authorIsCreator) {
                    com.viitube.proxy.proto.ProtoWriter palette = new com.viitube.proxy.proto.ProtoWriter();
                    palette.writeUInt32(1, 0xff606060);
                    palette.writeUInt32(2, 0xffffffff);
                    authorBadge.writeBytes(2, rawField(118483990, palette.toByteArray()));
                }
                renderer.addRawField(39, rawField(127214311, authorBadge.toByteArray()));
            }
            if (comment.creatorHearted) {
                com.viitube.proxy.proto.ProtoWriter heart = new com.viitube.proxy.proto.ProtoWriter();
                heart.writeMessage(1, nextThumbnails(avatarOrDefault(comment.creatorThumbnail), 48, 48));
                com.viitube.proxy.proto.ProtoWriter heartPalette = new com.viitube.proxy.proto.ProtoWriter();
                heartPalette.writeUInt32(2, 0xffff0000);
                heart.writeBytes(3, rawField(118483990, heartPalette.toByteArray()));
                if (!comment.heartTooltip.isEmpty()) heart.writeString(4, comment.heartTooltip);
                heart.writeBool(5, true);
                creatorHeart = rawField(128905810, heart.toByteArray());
            }
            if (InnertubeEndpoint.isValidVideoId(comment.videoId)
                    && !comment.id.equals(comment.authorId)
                    && comment.id.matches("[A-Za-z0-9_.-]+")) {
                renderer.addRawField(8, commentMenu(comment, "https://www.youtube.com/watch?v="
                        + comment.videoId + "&lc=" + comment.id));
            }
            if (!comment.postId.isEmpty() && comment.id.matches("[A-Za-z0-9_.-]+")) {
                renderer.addRawField(8, shareMenu("https://www.youtube.com/post/"
                        + comment.postId + "?lc=" + comment.id));
            }
        }
        if (isClient143853() && (!YouTubeAuth.signedIn()
                || comment.likeAction.isEmpty() || comment.dislikeAction.isEmpty())) {
            renderer.addRawField(10, signedOutCommentButtons(comment.likeCount, comment.replyCount,
                    creatorHeart, replyEndpoint, showReply));
            if (!comment.likeCount.isEmpty()) renderer.addRawField(28, formattedBytes(comment.likeCount));
        } else if (!comment.likeAction.isEmpty() && !comment.dislikeAction.isEmpty()) {
            // Like / dislike / reply row with the counts (commentRenderer fields 10 and 28).
            boolean liked = "LIKE".equals(comment.voteStatus);
            String without = comment.likeCount.isEmpty() ? "0" : comment.likeCount;
            String with = comment.likeCountLiked.isEmpty() ? bumpCount(without, 1) : comment.likeCountLiked;
            renderer.addRawField(10, actionButtons(comment.voteStatus, comment.likeAction,
                    comment.unlikeAction, comment.dislikeAction, comment.undislikeAction, with,
                    without, comment.replyCount, creatorHeart, replyEndpoint, showReply));
            renderer.addRawField(28, formattedBytes(liked ? with : without));
        } else if (creatorHeart != null) {
            renderer.addRawField(10, rawField(66744747, rawField(15, creatorHeart)));
        }
        return renderer;
    }

    private static byte[] commentReplyEndpoint(InnertubeEndpoint.Comment comment, long now) {
        if (!isClient143853()
                || (comment.replyToken.isEmpty() && !comment.replyCount.trim().isEmpty()
                    && !comment.replyCount.trim().equals("0"))
                || !(InnertubeEndpoint.isValidVideoId(comment.videoId)
                    || !comment.postId.isEmpty() && !comment.replyToken.isEmpty())
                || !comment.id.matches("[A-Za-z0-9_-]+")) return null;
        byte[] parent = new AndroidFullNextProto.CommentThreadRenderer()
                .setComment(new AndroidFullNextProto.CommentThreadRenderer.CommentWrapper()
                        .setComment(commentRenderer(comment, now, null, true, true))).toByteArray();
        String id = new ReplyPage(comment.videoId, comment.id, comment.replyToken, parent, comment.postId).browseId();
        com.viitube.proxy.proto.ProtoWriter command = new com.viitube.proxy.proto.ProtoWriter();
        command.writeString(1, id);
        command.writeBytes(3, formattedBytes(tr("Replies")));
        return rawField(141942083, command.toByteArray());
    }

    /**
     * The comments under a video, as the answer to the continuation the watch page asked for.
     * They go back as more entries for the section that is already on screen.
     */
    static byte[] commentsContinuation(List<InnertubeEndpoint.Comment> comments, long now,
                                       String continuationToken) {
        AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer section =
                nextSection();
        for (InnertubeEndpoint.Comment comment : comments) {
            section.addContent(nextSectionContents().addCommentThread(commentThread(comment, now)));
        }
        AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                .SingleColumnWatchNextResultsContents.Results results =
                new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                        .SingleColumnWatchNextResultsContents.Results()
                        .addContent(listEntry().addItemSectionRender(section));
        if (continuationToken != null && !continuationToken.isEmpty()) {
            results.addContinuation(nextContinuations(continuationToken));
        }
        // The same kind of answer the related videos give: the comments are the end of the list
        // of the watch page, and the app asks for the next page of that list as it scrolls.
        return new AndroidFullNextProto.Root().setContinuation(
                new AndroidFullNextProto.Root.ContinuationContents()
                        .addSectionListContinuation(results)).toByteArray();
    }

    /**
     * A page of the comments' own section (apps from 12 on): itemSectionContinuation (Root
     * continuationContents 50195462, itemSectionRenderer adpe {contents = 1, continuations = 2,
     * header = 5}). With {@code reloadVideoId} it is the first page of a sort choice, which
     * replaces the section and carries the menu showing that choice.
     */
    static byte[] commentsSection(List<InnertubeEndpoint.Comment> comments, long now,
                                  String continuationToken, String reloadVideoId, boolean newest,
                                  boolean disabled) {
        AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer section;
        if (disabled) {
            section = disabledCommentsSection();
        } else {
            section = nextSection();
            if (reloadVideoId != null) section.setSectionHeader(commentsHeader(reloadVideoId, newest));
            for (InnertubeEndpoint.Comment comment : comments) {
                section.addContent(nextSectionContents().addCommentThread(commentThread(comment, now)));
            }
            if (continuationToken != null && !continuationToken.isEmpty()) {
                section.addCommentRequest(commentRequest(continuationToken));
            }
        }
        return new AndroidFullNextProto.Root().setContinuation(
                new AndroidFullNextProto.Root.ContinuationContents()
                        .addItemSectionContinuation(section)).toByteArray();
    }

    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
            .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer
            disabledCommentsSection() {
        return nextSection().setSectionHeader(commentsTitleHeader()).addContent(
                nextSectionContents().addMessage(new VideoListProto.MessageRenderer()
                        .setText(browseRuns(tr("Comments are turned off.")))));
    }

    /** A native comments header containing a non-posting reply simplebox. */
    private static void addCommentSubmit(com.viitube.proxy.proto.ProtoWriter box, int endpoint, String params) {
        if (params.isEmpty()) return;
        com.viitube.proxy.proto.ProtoWriter action = new com.viitube.proxy.proto.ProtoWriter();
        action.writeString(1, params);
        com.viitube.proxy.proto.ProtoWriter button = new com.viitube.proxy.proto.ProtoWriter();
        button.writeBytes(7, rawField(endpoint, action.toByteArray()));
        box.writeBytes(1, rawField(65153809, button.toByteArray()));
    }

    private static byte[] replyComposerHeader(ReplyPage page) {
        com.viitube.proxy.proto.ProtoWriter box = new com.viitube.proxy.proto.ProtoWriter();     // acfi
        box.writeBytes(3, browseThumbnails(avatarOrDefault(YouTubeAuth.accountPhoto()), 48, 48).toByteArray());
        box.writeBytes(4, formattedBytes(tr("Add a public reply...")));
        // The native reply avatar size, rather than the larger parent-comment size.
        box.writeInt32(12, 2);
        if (isClient143853()) {
            String params = CommentActions.remember("comment/create_comment_reply",
                    CommentActions.replyParams(page.videoId, page.commentId), page.videoId);
            addCommentSubmit(box, 66712070, params);
        }
        com.viitube.proxy.proto.ProtoWriter header = new com.viitube.proxy.proto.ProtoWriter();
        header.writeBytes(2, rawField(93764576, box.toByteArray()));
        return rawField(105977417, header.toByteArray());
    }

    /** A native browse tab for the replies engagement panel, or its next page. */
    static byte[] repliesPage(ReplyPage page, List<InnertubeEndpoint.Comment> replies, long now,
                              String continuationToken, boolean first) {
        com.viitube.proxy.proto.ProtoWriter section = new com.viitube.proxy.proto.ProtoWriter();
        com.viitube.proxy.proto.ProtoWriter list = new com.viitube.proxy.proto.ProtoWriter();
        if (first) {
            com.viitube.proxy.proto.ProtoWriter parent = new com.viitube.proxy.proto.ProtoWriter();
            parent.writeRawBytes(page.parent);
            parent.writeBool(10, true);
            section.writeBytes(1, rawField(62285833, parent.toByteArray()));
            if (YouTubeAuth.signedIn() && InnertubeEndpoint.isValidVideoId(page.videoId)) {
                // A section header is drawn before its contents, so give the parent its own section.
                list.writeBytes(1, rawField(50195462, section.toByteArray()));
                section = new com.viitube.proxy.proto.ProtoWriter();
                section.writeBytes(5, replyComposerHeader(page));
            }
        }
        for (InnertubeEndpoint.Comment reply : replies) {
            AndroidFullNextProto.CommentThreadRenderer thread = new AndroidFullNextProto.CommentThreadRenderer()
                    .setHideDivider(true)
                    .setComment(new AndroidFullNextProto.CommentThreadRenderer.CommentWrapper()
                            .setComment(commentRenderer(reply, now, null, false, false)));
            section.writeBytes(1, rawField(62285833, thread.toByteArray()));
        }
        list.writeBytes(1, rawField(50195462, section.toByteArray()));
        if (continuationToken != null && !continuationToken.isEmpty()) {
            com.viitube.proxy.proto.ProtoWriter token = new com.viitube.proxy.proto.ProtoWriter();
            token.writeString(1, continuationToken);
            list.writeBytes(2, rawField(52047593, token.toByteArray()));
        }
        if (!first) return rawField(10, rawField(49399797, list.toByteArray()));
        com.viitube.proxy.proto.ProtoWriter tab = new com.viitube.proxy.proto.ProtoWriter();
        tab.writeInt32(3, 1);
        tab.writeBytes(4, rawField(49399797, list.toByteArray()));
        return rawField(9, rawField(58173949, rawField(1, rawField(58174010, tab.toByteArray()))));
    }

    static byte[] postDetailPage(ChannelEndpoint.Post post, ChannelEndpoint.ChannelInfo channel,
                                 String postParams, List<InnertubeEndpoint.Comment> comments,
                                 String createParams, long now, String continuationToken,
                                 boolean first, boolean loadError) {
        return postDetailPage(post, channel, postParams, comments, createParams, now, continuationToken,
                first, loadError, "", java.util.Collections.<String[]>emptyList());
    }

    static byte[] postDetailPage(ChannelEndpoint.Post post, ChannelEndpoint.ChannelInfo channel,
                                 String postParams, List<InnertubeEndpoint.Comment> comments,
                                 String createParams, long now, String continuationToken,
                                 boolean first, boolean loadError, String count, List<String[]> sorts) {
        return postDetailPage(post, channel, postParams, comments, createParams, now, continuationToken,
                first, loadError, count, sorts, false);
    }

    static byte[] postDetailPage(ChannelEndpoint.Post post, ChannelEndpoint.ChannelInfo channel,
                                 String postParams, List<InnertubeEndpoint.Comment> comments,
                                 String createParams, long now, String continuationToken,
                                 boolean first, boolean loadError, String count, List<String[]> sorts,
                                 boolean reloadPage) {
        com.viitube.proxy.proto.ProtoWriter list = new com.viitube.proxy.proto.ProtoWriter();
        if (first) {
            list.writeBytes(1, rawField(50195462,
                    rawField(1, rawField(62285833, communityPost(post).toByteArray()))));
            com.viitube.proxy.proto.ProtoWriter author = new com.viitube.proxy.proto.ProtoWriter();
            author.writeBytes(1, formattedBytes(post.author));
            if (!post.authorId.isEmpty()) {
                author.writeMessage(2, nextChannelNavigation(post.authorId));
                String subscribers = channel == null ? "" : channel.subscribers;
                AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents subscribe =
                        nextSubscribeButton(post.authorId, subscribers);
                if (!subscribers.isEmpty()) subscribe.setLongSubscriberCount(nextRuns(subscriberText(subscribers)));
                author.writeBytes(3, rawField(55419609, subscribe.toByteArray()));
            }
            list.writeBytes(1, rawField(50195462, rawField(1, rawField(156330933, author.toByteArray()))));
        }
        com.viitube.proxy.proto.ProtoWriter section = new com.viitube.proxy.proto.ProtoWriter();
        if (first) {
            com.viitube.proxy.proto.ProtoWriter header = new com.viitube.proxy.proto.ProtoWriter();
            header.writeBytes(1, formattedBytes(tr("Comments")));
            header.writeBytes(10, formattedBytes(tr("Comments")));
            String commentCount = count.isEmpty() && post != null ? post.comments : count;
            if (!commentCount.isEmpty()) header.writeBytes(11, formattedBytes(commentCount));
            com.viitube.proxy.proto.ProtoWriter menu = new com.viitube.proxy.proto.ProtoWriter();
            for (String[] sort : sorts) {
                com.viitube.proxy.proto.ProtoWriter reload = new com.viitube.proxy.proto.ProtoWriter();
                reload.writeString(1, YoutubeiEndpoint.postSortToken(postParams, sort[1]));
                com.viitube.proxy.proto.ProtoWriter item = new com.viitube.proxy.proto.ProtoWriter();
                item.writeString(1, tr(sort[0]));
                item.writeBool(2, "1".equals(sort[2]));
                item.writeBytes(3, rawField(60487319, reload.toByteArray()));
                menu.writeBytes(1, item.toByteArray());
            }
            if (!sorts.isEmpty()) {
                menu.writeString(2, tr("Sort by"));
                header.writeBytes(3, rawField(76818770, menu.toByteArray()));
            }
            boolean signedIn = YouTubeAuth.signedIn();
            String params = signedIn ? CommentActions.rememberPost(createParams, postParams) : "";
            if (!signedIn || !params.isEmpty()) {
                com.viitube.proxy.proto.ProtoWriter box = new com.viitube.proxy.proto.ProtoWriter();
                box.writeMessage(3, browseThumbnails(
                        avatarOrDefault(signedIn ? YouTubeAuth.accountPhoto() : ""), 88, 88));
                box.writeBytes(4, formattedBytes(tr("Add a public comment...")));
                if (signedIn) {
                    addCommentSubmit(box, 68212148, params);
                } else {
                    com.viitube.proxy.proto.ProtoWriter button = new com.viitube.proxy.proto.ProtoWriter();
                    button.writeBytes(7, rawField(49706687, new byte[0]));
                    box.writeBytes(1, rawField(65153809, button.toByteArray()));
                }
                header.writeBytes(2, rawField(93764576, box.toByteArray()));
            }
            section.writeBytes(5, rawField(105977417, header.toByteArray()));
        }
        for (InnertubeEndpoint.Comment comment : comments) {
            section.writeBytes(1, rawField(62285833, commentThread(comment, now).toByteArray()));
        }
        if (loadError) {
            VideoListProto.MessageRenderer error = new VideoListProto.MessageRenderer().setText(
                    browseRuns(tr("Couldn't load the remaining comments.")));
            section.writeBytes(1, rawField(58508690, error.toByteArray()));
        }
        list.writeBytes(1, rawField(50195462, section.toByteArray()));
        if (continuationToken != null && !continuationToken.isEmpty()) {
            com.viitube.proxy.proto.ProtoWriter token = new com.viitube.proxy.proto.ProtoWriter();
            token.writeString(1, continuationToken);
            list.writeBytes(2, rawField(52047593, token.toByteArray()));
        }
        if (!first || reloadPage) return rawField(10, rawField(49399797, list.toByteArray()));
        com.viitube.proxy.proto.ProtoWriter tab = new com.viitube.proxy.proto.ProtoWriter();
        tab.writeInt32(3, 1);
        tab.writeBytes(4, rawField(49399797, list.toByteArray()));
        com.viitube.proxy.proto.ProtoWriter response = new com.viitube.proxy.proto.ProtoWriter();
        response.writeBytes(9, rawField(58173949, rawField(1, rawField(58174010, tab.toByteArray()))));
        response.writeMessage(13, textHeader(tr("Post")));
        return response.toByteArray();
    }

    static byte[] highlightedCommentPage(InnertubeEndpoint.Comment comment, String title, String videoId,
                                         boolean reply, List<InnertubeEndpoint.Comment> comments,
                                         long now, String continuationToken, boolean first, boolean loadError) {
        com.viitube.proxy.proto.ProtoWriter list = new com.viitube.proxy.proto.ProtoWriter();
        if (first && ((title != null && !title.trim().isEmpty())
                || InnertubeEndpoint.isValidVideoId(videoId))) {
            com.viitube.proxy.proto.ProtoWriter context = new com.viitube.proxy.proto.ProtoWriter();
            String label = title == null || title.trim().isEmpty()
                    ? tr("Comments on this video") : tr("Comments on") + " \"" + title.trim() + "\"";
            context.writeBytes(1, formattedBytes(label));
            if (InnertubeEndpoint.isValidVideoId(videoId)) {
                context.writeMessage(2, browseThumbnails(hqThumbnail(videoId), 480, 270));
                com.viitube.proxy.proto.ProtoWriter watch = new com.viitube.proxy.proto.ProtoWriter();
                watch.writeString(1, videoId);
                if (comment != null) {
                    NotificationCommentPage target = new NotificationCommentPage(videoId, "", comment.id);
                    if (target.valid()) watch.writeString(5, target.browseId());
                }
                context.writeBytes(3, rawField(48687757, watch.toByteArray()));
            }
            list.writeBytes(1, rawField(50195462,
                    rawField(1, rawField(207007878, context.toByteArray()))));
        }
        com.viitube.proxy.proto.ProtoWriter section = new com.viitube.proxy.proto.ProtoWriter();
        if (first) {
            AndroidFullNextProto.CommentThreadRenderer highlighted = commentThread(comment, now);
            highlightComment(highlighted, reply);
            section.writeBytes(1, rawField(62285833, highlighted.toByteArray()));
        }
        for (InnertubeEndpoint.Comment other : comments) {
            section.writeBytes(1, rawField(62285833, commentThread(other, now).toByteArray()));
        }
        list.writeBytes(1, rawField(50195462, section.toByteArray()));
        if (loadError) {
            VideoListProto.ItemSectionRenderer error = new VideoListProto.ItemSectionRenderer()
                    .addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                            .addMessage(new VideoListProto.MessageRenderer().setText(
                                    browseRuns(tr("Couldn't load the remaining comments.")))));
            list.writeBytes(1, rawField(50195462, error.toByteArray()));
        }
        if (continuationToken != null && !continuationToken.isEmpty()) {
            com.viitube.proxy.proto.ProtoWriter token = new com.viitube.proxy.proto.ProtoWriter();
            token.writeString(1, continuationToken);
            list.writeBytes(2, rawField(52047593, token.toByteArray()));
        }
        if (!first) return rawField(10, rawField(49399797, list.toByteArray()));
        com.viitube.proxy.proto.ProtoWriter tab = new com.viitube.proxy.proto.ProtoWriter();
        tab.writeInt32(3, 1);
        tab.writeBytes(4, rawField(49399797, list.toByteArray()));
        com.viitube.proxy.proto.ProtoWriter response = new com.viitube.proxy.proto.ProtoWriter();
        response.writeBytes(9, rawField(58173949, rawField(1, rawField(58174010, tab.toByteArray()))));
        response.writeMessage(13, textHeader(tr("Comments")));
        return response.toByteArray();
    }

    static byte[] highlightedCommentUnavailable() {
        List<VideoListProto.AccountTabLink> links = new java.util.ArrayList<VideoListProto.AccountTabLink>();
        links.add(browseLink(tr("Couldn't load this comment."), ICON_PIVOT_INBOX, null));
        return linkPage("VTP_NOTIFICATION_COMMENT_ERROR", tr("Comments"), links);
    }

    /** The token the app sends back to ask for the comments of a video. */
    private static AndroidFullNextProto.NextRequest commentRequest(String token) {
        return new AndroidFullNextProto.NextRequest().addContinuation(
                new AndroidFullNextProto.NextRequest.ContinuationData().setToken(token));
    }

    /** More related videos for the list under a video, as the answer to a continuation request. */
    static byte[] relatedContinuation(List<InnertubeEndpoint.Video> related, long now,
                                      String continuationToken) {
        AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                .SingleColumnWatchNextResultsContents.Results results =
                new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                        .SingleColumnWatchNextResultsContents.Results()
                        .addContent(listEntry().addItemSectionRender(relatedSection(related)));
        if (continuationToken != null && !continuationToken.isEmpty()) {
            results.addContinuation(nextContinuations(continuationToken));
        }
        return new AndroidFullNextProto.Root().setContinuation(
                new AndroidFullNextProto.Root.ContinuationContents()
                        .addSectionListContinuation(results)).toByteArray();
    }

    /** The subscribe button; the 2017 apps read the subscriber count out of it. */
    private static AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents
            nextSubscribeButton(String channelId, String subscribers) {
        AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents subscribe =
                new AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents()
                        .setChannelId(channelId)
                        .setInt3(AccountActions.isSubscribed(channelId) ? 1 : 0).setInt4(1).setInt6(0).setInt8(0)
                        .setSubscribeButton(nextRunsBold("SUBSCRIBE"))
                        .setSubscribedLabel(nextRunsBold("SUBSCRIBED"))
                        .setSubscribeLabel(nextRunsBold("SUBSCRIBE"))
                        .setUnsubscribeLabel(nextRunsBold("UNSUBSCRIBE"))
                        .addAction(new AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents
                                .SubAction().addSubscr1(new AndroidFullNextProto.AuthorRendererData
                                        .SubscribeButtonData.SubContents.SubAction.Sub1()
                                        .setId(channelId).setParams("b")))
                        .addAction(new AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents
                                .SubAction().addSubscr2(new AndroidFullNextProto.AuthorRendererData
                                        .SubscribeButtonData.SubContents.SubAction.Sub2()
                                        .setId(channelId).setParams("c")))
                        .setIdentifier("watch-subscribe");
        if (isClient143853()) {
            subscribe.setInt8(1).setNotificationPreferenceButton(notificationBell(264));
        }
        long count = parseCount(subscribers);
        if (count > 0) {
            // Field 20 is the line of the expanded panel and field 23 the one of the collapsed
            // panel, the other way round from what their names on the reference server suggest.
            subscribe.setShortSubscriberCount(nextRuns(fullCount(count, "subscriber", "subscribers")));
            subscribe.setLongSubscriberCount(nextRuns(shortCount(count, "subscribers")));
        }
        return subscribe;
    }

    private static void channelNotificationBell(VideoListProto.SubscribeButtonData.SubContents subscribe) {
        if (isClient143853()) {
            subscribe.setInt8(1).setNotificationPreferenceButton(notificationBell(269));
        }
    }

    private static byte[] notificationBell(int icon) {
        com.viitube.proxy.proto.ProtoWriter button = new com.viitube.proxy.proto.ProtoWriter();
        button.writeInt32(3, 1);
        button.writeBytes(8, iconBytes(icon));
        com.viitube.proxy.proto.ProtoWriter state = new com.viitube.proxy.proto.ProtoWriter();
        state.writeInt32(1, 1);
        state.writeInt32(2, 1);
        state.writeBytes(3, rawField(65153809, button.toByteArray()));
        com.viitube.proxy.proto.ProtoWriter toggle = new com.viitube.proxy.proto.ProtoWriter();
        toggle.writeBytes(1, state.toByteArray());
        toggle.writeInt32(2, 1);
        return rawField(136076983, toggle.toByteArray());
    }

    /** The 14.38.53 client can open its own share panel from an embedded response. */
    private static AndroidFullNextProto.ButtonEndpoint nativeShareEndpoint(String url, String title) {
        com.viitube.proxy.proto.ProtoWriter app = new com.viitube.proxy.proto.ProtoWriter();
        app.writeMessage(3, new AndroidFullNextProto.ButtonEndpoint.ShareIntent.Extra()
                .setKey("android.intent.extra.TEXT").setValue(url));
        if (!title.isEmpty()) app.writeMessage(3, new AndroidFullNextProto.ButtonEndpoint.ShareIntent.Extra()
                .setKey("android.intent.extra.SUBJECT").setValue(title));
        com.viitube.proxy.proto.ProtoWriter panel = new com.viitube.proxy.proto.ProtoWriter();
        panel.writeString(2, url);
        panel.writeBytes(5, formattedBytes(tr("Share")));
        panel.writeBytes(6, formattedBytes(tr("Copy link")));
        panel.writeBytes(7, rawField(61096701, app.toByteArray()));
        byte[] response = rawField(2, rawField(64907033, panel.toByteArray()));
        String encoded = android.util.Base64.encodeToString(response,
                android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP);
        return new AndroidFullNextProto.ButtonEndpoint().setNativeSharePanel(encoded);
    }

    /** Older clients use the system share sheet. */
    private static AndroidFullNextProto.ButtonEndpoint shareEndpoint(String videoId, String title) {
        if (isClient143853()) return nativeShareEndpoint("https://youtu.be/" + videoId, title);
        AndroidFullNextProto.ButtonEndpoint.ShareIntent share =
                new AndroidFullNextProto.ButtonEndpoint.ShareIntent()
                        .setType("text/plain")
                        .setChooserTitle(tr("Share"))
                        .addExtras(new AndroidFullNextProto.ButtonEndpoint.ShareIntent.Extra()
                                .setKey("android.intent.extra.TEXT")
                                .setValue("https://youtu.be/" + videoId))
                        .addExtras(new AndroidFullNextProto.ButtonEndpoint.ShareIntent.Extra()
                                .setKey("android.intent.extra.SUBJECT")
                                .setValue(title));
        return new AndroidFullNextProto.ButtonEndpoint().setShare(share);
    }

    /**
     * The like or the dislike button: a toggle whose taps send likeEndpoints (like/like or
     * like/dislike, then like/removelike), which the proxy carries out on the signed-in account.
     * Toggled, it shows the count one higher.
     */
    private static AndroidFullNextProto.SlimMetadataButton likeButton(String videoId, boolean like,
                                                                     long count, String label,
                                                                     boolean rated) {
        // Already rated: the count includes the account's own vote, so "off" is one lower.
        long off = rated ? Math.max(0, count - 1) : count;
        AndroidFullNextProto.ToggleButtonRenderer toggle = new AndroidFullNextProto.ToggleButtonRenderer()
                .setIsToggled(rated ? 1 : 0)
                .setDefaultIcon(new AndroidFullNextProto.IconContainer()
                        .setIconType(like ? ICON_LIKE : ICON_DISLIKE))
                // LIKE_SELECTED / DISLIKE_SELECTED: the blue thumbs (IconType 301/302, gsu).
                .setToggledIcon(new AndroidFullNextProto.IconContainer()
                        .setIconType(like ? ICON_LIKE_SELECTED : ICON_DISLIKE_SELECTED))
                .setDefaultText(nextRuns(off > 0 ? shortNumber(off) : label))
                .setToggledText(nextRuns(shortNumber(off + 1)))
                .setDefaultServiceEndpoint(new LikeProto.Endpoint(
                        like ? LikeProto.LIKE : LikeProto.DISLIKE, videoId))
                .setToggledServiceEndpoint(new LikeProto.Endpoint(LikeProto.INDIFFERENT, videoId));
        return new AndroidFullNextProto.SlimMetadataButton()
                .setToggleButton(new LikeProto.SlimToggleButton(videoId, like, toggle));
    }

    /** One of the buttons under the video of the 2017 apps' watch page. */
    private static AndroidFullNextProto.SlimMetadataButton slimButton(int icon, String text) {
        return slimButton(icon, text, null);
    }

    private static AndroidFullNextProto.SlimMetadataButton slimButton(int icon, String text,
                                                                     AndroidFullNextProto.ButtonEndpoint endpoint) {
        AndroidFullNextProto.ButtonRenderer button = new AndroidFullNextProto.ButtonRenderer()
                .setText(nextRuns(text))
                .setIcon(new AndroidFullNextProto.IconContainer().setIconType(icon));
        if (endpoint != null) {
            button.setServiceEndpoint(endpoint).setNavigationEndpoint(endpoint);
        }
        return new AndroidFullNextProto.SlimMetadataButton().addButton(
                new AndroidFullNextProto.SlimMetadataButton.SlimMetadataButtonRenderer().setButton(
                        new AndroidFullNextProto.SlimMetadataButton.SlimMetadataButtonRenderer
                                .ButtonContainer().setButton(button)));
    }

    private static AndroidFullNextProto.ToggleButtonRenderer saveToggle(String videoId) {
        AndroidFullNextProto.ButtonEndpoint endpoint =
                new AndroidFullNextProto.ButtonEndpoint().setAddToPlaylist(videoId);
        return new AndroidFullNextProto.ToggleButtonRenderer()
                .setIsToggled(AccountActions.isSaved(videoId) ? 1 : 0)
                .setDefaultIcon(new AndroidFullNextProto.IconContainer().setIconType(ICON_ADDTO))
                .setToggledIcon(new AndroidFullNextProto.IconContainer().setIconType(ICON_PLAYLIST_ADD_CHECK))
                .setDefaultText(nextRuns(tr("Save"))).setToggledText(nextRuns(tr("Saved")))
                .setDefaultServiceEndpoint(endpoint).setToggledServiceEndpoint(endpoint);
    }

    private static AndroidFullNextProto.SlimMetadataButton saveButton(String videoId) {
        if (!isClient143853()) return slimButton(ICON_ADDTO, tr("Save"),
                new AndroidFullNextProto.ButtonEndpoint().setAddToPlaylist(videoId));
        com.viitube.proxy.proto.ProtoWriter save = new com.viitube.proxy.proto.ProtoWriter();
        save.writeMessage(1, new AndroidFullNextProto.ButtonEndpoint().setAddToPlaylist(videoId));
        save.writeBytes(2, rawField(79971800, saveToggle(videoId).toByteArray()));
        return new AndroidFullNextProto.SlimMetadataButton().setSaveButton(save.toByteArray());
    }

    /**
     * The watch metadata of the 2017 apps: title, the collapsed and the expanded subtitle, the
     * like and dislike buttons, the channel row and the description (the apps show it after the
     * panel is expanded).
     */
    /** Apps from this version on get "Up next" with the Autoplay switch over the related videos. */
    static final int AUTOPLAY_SWITCH_VERSION = 11;
    /** The only major version that loads comments from the Google+ API. */
    static final int PLUS_COMMENTS_VERSION = 10;
    /** 10.x commentsEntryPointRenderer: the place of the comments in the watch list. */
    private static final int COMMENTS_ENTRY_POINT = 51901115;

    /** Apps from this version on draw a Download button in the row under a video. */
    private static final int DOWNLOAD_BUTTON_VERSION = 14;

    private static byte[] categoryMetadataRows(String category) {
        if (!isClient143853() || category == null || category.trim().isEmpty()) return null;
        com.viitube.proxy.proto.ProtoWriter valueRun = new com.viitube.proxy.proto.ProtoWriter();
        valueRun.writeString(1, category.trim());
        valueRun.writeUInt32(8, 0xff065fd4);
        com.viitube.proxy.proto.ProtoWriter row = new com.viitube.proxy.proto.ProtoWriter();
        row.writeBytes(1, formattedBytes(tr("Category")));
        row.writeBytes(2, rawField(1, valueRun.toByteArray()));
        byte[] supportedRow = rawField(71300886, row.toByteArray());
        return rawField(71271859, rawField(1, supportedRow));
    }

    private static AndroidFullNextProto.SlimVideoMetadataRenderer slimMetadata(
            InnertubeEndpoint.WatchPage page,
            AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents subscribe,
            long now, int clientMajorVersion) {
        InnertubeEndpoint.Video video = page.video;
        long views = parseCount(video.views);
        long likes = parseCount(video.likes);
        String published = publishedOn(video.published, page.dateText);
        String description = descriptionWithPublishedDate(video.description, published);
        String expanded = fullCount(views, "view", "views");

        AndroidFullNextProto.SlimVideoMetadataRenderer slim =
                new AndroidFullNextProto.SlimVideoMetadataRenderer()
                        .setTitle(nextRuns(video.title))
                        .setCollapsedSubtitle(nextRuns(shortCount(views, "views")))
                        .setExpandedSubtitle(nextRuns(expanded))
                        .setVideoId(video.id);
        byte[] hashtagBadge = watchHashtagBadge(video.title, video.description);
        if (hashtagBadge != null) slim.setTopBadge(hashtagBadge);
        if (!description.isEmpty()) slim.setDescription(watchDescription(description));
        slim.setMetadataRows(categoryMetadataRows(video.category));
        long dislikes = parseCount(video.dislikes);
        slim.addButtons(likeButton(video.id, true, likes, tr("Like"), "LIKE".equals(page.likeStatus)));
        slim.addButtons(likeButton(video.id, false, dislikes, tr("Dislike"), "DISLIKE".equals(page.likeStatus)));
        slim.addButtons(slimButton(ICON_SHARE, tr("Share"), shareEndpoint(video.id, video.title)));
        if (clientMajorVersion >= DOWNLOAD_BUTTON_VERSION) {
            slim.addButtons(slimButton(ICON_DOWNLOAD, tr("Download")));
        }
        slim.addButtons(saveButton(video.id));

        AndroidFullNextProto.SlimOwner.SlimOwnerRenderer owner =
                new AndroidFullNextProto.SlimOwner.SlimOwnerRenderer()
                        .setAvatar(nextThumbnails(avatarOrDefault(page.ownerAvatar), 88, 88))
                        .setTitle(nextRuns(video.channel));
        if (!video.channelId.isEmpty()) owner.setNavigation(nextChannelNavigation(video.channelId));
        owner.setSubscribeButton(new AndroidFullNextProto.SlimOwner.SlimOwnerRenderer
                .SubscribeContainer().addButton(subscribe));
        slim.setOwner(new AndroidFullNextProto.SlimOwner().addOwner(owner));
        return slim;
    }

    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
            .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer nextSection() {
        return new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer();
    }

    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
            .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer
            .ItemSectionRendererContents nextSectionContents() {
        return new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer
                .ItemSectionRendererContents();
    }

    // ------------------------------------------------------------------ player (android_player)

    static final class PlayerInfo {
        String videoId = "";
        String title = "";
        int lengthSeconds;
        String channelId = "";
        String author = "";
        String description = "";
        long viewCount;
        boolean isLiveContent = true;
        String storyboardSpec = "";
        boolean isEquirectangular;
        AndroidPlayerProto.Root.InfoCards infoCards;
        /** Set when there is nothing to play; the app shows it instead of starting the player. */
        String error = "";
        final java.util.List<StreamFormat> formats = new java.util.ArrayList<StreamFormat>();
        final java.util.List<CaptionTrack> captions = new java.util.ArrayList<CaptionTrack>();
    }

    /** One subtitle track of the player answer. */
    static final class CaptionTrack {
        final String url;
        final String name;
        final String languageCode;
        final String vssId;
        final boolean translatable;

        CaptionTrack(String url, String name, String languageCode, String vssId, boolean translatable) {
            this.url = url;
            this.name = name;
            this.languageCode = languageCode;
            this.vssId = vssId;
            this.translatable = translatable;
        }
    }

    static final class StreamFormat {
        final int itag;
        final String url;
        final int width;
        final int height;
        final String quality;
        final String label;
        final String mimeType;
        int sortKey;
        /** Set when the format belongs in the adaptive list of the answer instead of the plain one. */
        boolean adaptive;
        int bitrate;
        long contentLength;
        int[] initRange;
        int[] indexRange;

        StreamFormat(int itag, String url, int width, int height, String quality, String label,
                     String mimeType) {
            this.itag = itag;
            this.url = url;
            this.width = width;
            this.height = height;
            this.quality = quality;
            this.label = label;
            this.mimeType = mimeType;
            this.sortKey = height;
        }
    }

    static StreamFormat withDimensions(StreamFormat format, int[] dimensions) {
        if (dimensions == null || dimensions.length != 2
                || dimensions[0] <= 0 || dimensions[1] <= 0) return format;
        StreamFormat resized = new StreamFormat(format.itag, format.url, dimensions[0], dimensions[1],
                format.quality, format.label, format.mimeType);
        resized.sortKey = format.sortKey;
        return resized;
    }

    static StreamFormat progressive360p(String url) {
        return new StreamFormat(18, url, 640, 360, "medium", "360p",
                "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"");
    }

    /**
     * The audio-only file the apps ask for when they play a video in the background. Without one
     * they log "No streaming data available for background playback" and stop at the lock screen.
     */
    static StreamFormat audioOnly(String url) {
        return new StreamFormat(140, url, 0, 0, "tiny", "",
                "audio/mp4; codecs=\"mp4a.40.2\"");
    }

    /**
     * The sound of the video as an adaptive stream. The apps keep two lists of formats: playing
     * a video on screen reads the plain one, playing it in the background reads the adaptive one
     * and only accepts itag 139 or 140 in it ("Audio not supported/available" otherwise), so the
     * same file is offered in both.
     */
    static StreamFormat adaptiveAudio(int itag, String url, String mimeType, int bitrate,
                                      long contentLength, int[] initRange, int[] indexRange) {
        StreamFormat format = new StreamFormat(itag == 139 ? 139 : 140, url, 0, 0, "tiny", "",
                mimeType.isEmpty() ? "audio/mp4; codecs=\"mp4a.40.2\"" : mimeType);
        format.adaptive = true;
        format.bitrate = bitrate;
        format.contentLength = contentLength;
        format.initRange = initRange;
        format.indexRange = indexRange;
        return format;
    }

    static StreamFormat muxed720p(String url) {
        return muxedQuality(720, url);
    }

    /**
     * One quality of the stream this proxy muxes. The itag and the quality name are YouTube's
     * own for that height - 17, 36, 18, 59, 22, 37 - because that is the table these apps were
     * written against; a number they do not know is dropped from their quality menu.
     */
    static StreamFormat muxedQuality(int height, String url) {
        int itag;
        String quality;
        if (height >= 1080) {
            itag = 37;
            quality = "hd1080";
        } else if (height >= 720) {
            itag = 22;
            quality = "hd720";
        } else if (height >= 480) {
            itag = 59;
            quality = "large";
        } else if (height >= 360) {
            itag = 18;
            quality = "medium";
        } else if (height >= 240) {
            itag = 36;
            quality = "small";
        } else {
            itag = 17;
            quality = "tiny";
        }
        // The H.264 level has to allow the size: the app drops a format its decoder cannot take,
        // and level 3.1 (64001F) stops at 720p - 1080p is level 4.0 (640028), as YouTube's own.
        String level = height > 720 ? "640028" : "64001F";
        return new StreamFormat(itag, url, height * 16 / 9, height, quality, height + "p",
                "video/mp4; codecs=\"avc1." + level + ", mp4a.40.2\"");
    }

    static boolean validStoryboardSpec(String spec) {
        if (spec == null || spec.length() > 16384) return false;
        String[] parts = spec.split("\\|", -1);
        if (parts.length < 2 || !parts[0].startsWith("https://")) return false;
        for (int i = 1; i < parts.length; i++) {
            String[] fields = parts[i].split("#", -1);
            if (fields.length != 8 || fields[6].isEmpty() || fields[7].isEmpty()) return false;
            try {
                for (int j = 0; j < 5; j++) {
                    if (Integer.parseInt(fields[j]) <= 0) return false;
                }
                if (Long.parseLong(fields[5]) < 0
                        || (long) Integer.parseInt(fields[3]) * Integer.parseInt(fields[4])
                        > Integer.MAX_VALUE) return false;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return true;
    }

    static byte[] player(PlayerInfo info, int clientMajorVersion) {
        AndroidPlayerProto.Root root = new AndroidPlayerProto.Root();
        AndroidPlayerProto.Root.PlayabilityStatus playability = new AndroidPlayerProto.Root.PlayabilityStatus();
        if (info.error.isEmpty() && !info.formats.isEmpty()) {
            playability.setStatus(0).setPlayableInEmbed(1).setContentParams("CAESAggB");
        } else {
            // Innertube status 2 is UNPLAYABLE; the reason is shown to the user.
            playability.setStatus(2).setError(info.error.isEmpty()
                    ? "This video is not available on this device" : info.error);
        }
        root.addPlayability(playability);

        if ((clientMajorVersion == 14 || clientMajorVersion == 15)
                && info.error.isEmpty() && !info.formats.isEmpty() && info.infoCards != null) {
            root.setCards(info.infoCards);
        }

        if (clientMajorVersion == 14 && info.error.isEmpty() && !info.formats.isEmpty()
                && !info.isLiveContent && info.lengthSeconds > 0
                && info.lengthSeconds <= Integer.MAX_VALUE / 1000
                && validStoryboardSpec(info.storyboardSpec)) {
            root.addStoryboard(new AndroidPlayerProto.Root.StoryboardData()
                    .addSb(new AndroidPlayerProto.Root.StoryboardData
                            .SbContainer().setSbLink(info.storyboardSpec)));
        }

        if (clientMajorVersion == 14 && info.error.isEmpty()
                && !info.formats.isEmpty() && (!info.isLiveContent || info.isEquirectangular)) {
            AndroidPlayerProto.Root.PlayerConfig config = new AndroidPlayerProto.Root.PlayerConfig();
            // The progressive-stream fallback uses MediaPlayer, which has neither native capability.
            AndroidPlayerProto.Root.PlayerConfig.MediaPlayerConfig media =
                    new AndroidPlayerProto.Root.PlayerConfig.MediaPlayerConfig()
                            .setExoPlayerV2Enabled(true);
            if (!info.isLiveContent) {
                media.setPlaybackSpeedSupported(true);
                config.setPlaybackSpeed(new AndroidPlayerProto.Root.PlayerConfig.PlaybackSpeedConfig()
                        .setUnavailable(false).setEnabled(true));
            }
            config.setMediaPlayer(media);
            if (info.isEquirectangular) {
                config.setVr(new AndroidPlayerProto.Root.PlayerConfig.VrConfig().setSupported(true));
            }
            root.addPlayerconfigmsg(config);
        }

        if (!info.formats.isEmpty()) {
            AndroidPlayerProto.Root.PlayerFormats formats = new AndroidPlayerProto.Root.PlayerFormats()
                    .setExpiresInSeconds(21540);
            for (StreamFormat format : info.formats) {
                AndroidPlayerProto.Root.PlayerFormats.Format entry =
                        new AndroidPlayerProto.Root.PlayerFormats.Format()
                                .setFormatId(format.itag)
                                .setUrl(format.url)
                                .setMimeType(format.mimeType)
                                .setVideoWidth(format.width)
                                .setVideoHeight(format.height)
                                .setVideoQuality(format.quality)
                                .setQualityLabel(format.label)
                                .setSortKey(format.sortKey);
                // The APK's spherical renderer reads projection field 27, not the MP4 dimensions.
                if (clientMajorVersion == 14 && info.isEquirectangular
                        && format.mimeType.startsWith("video/")) {
                    entry.setProjectionType(2);
                }
                if (!format.adaptive) {
                    formats.addNondashFormat(entry);
                    continue;
                }
                entry.setTotalBitrate(format.bitrate).setContentLength(format.contentLength);
                if (format.initRange != null) {
                    entry.addInitRange(new AndroidPlayerProto.NumberRange()
                            .setStart(format.initRange[0]).setEnd(format.initRange[1]));
                }
                if (format.indexRange != null) {
                    entry.addIndexRange(new AndroidPlayerProto.NumberRange()
                            .setStart(format.indexRange[0]).setEnd(format.indexRange[1]));
                }
                formats.addDashFormat(entry);
            }
            root.addFormats(formats);
        }

        // The subtitle tracks. The app fetches the link of a track as it is, so it points back
        // at this proxy, which turns YouTube's own answer into the transcript these apps read.
        if (!info.captions.isEmpty()) {
            AndroidPlayerProto.Root.CaptionTracks.Contents tracks =
                    new AndroidPlayerProto.Root.CaptionTracks.Contents();
            for (CaptionTrack track : info.captions) {
                tracks.addTrack(new AndroidPlayerProto.Root.CaptionTracks.Contents.CaptionTrack()
                        .setUrl(track.url)
                        .addName(new AndroidPlayerProto.TextRuns().addRun(
                                new AndroidPlayerProto.TextRuns.TextRun().setText(track.name)))
                        .setVssId(track.vssId)
                        .setLanguageCode(track.languageCode)
                        .setIsTranslatable(track.translatable ? 1 : 0));
            }
            // The audio track the subtitles belong to. Without it the app has nothing to read
            // the list of tracks out of, and starting the video ends in a NullPointerException.
            AndroidPlayerProto.Root.CaptionTracks.Contents.AudioTracks audio =
                    new AndroidPlayerProto.Root.CaptionTracks.Contents.AudioTracks();
            for (int i = 0; i < info.captions.size(); i++) audio.addCaptionTrackIndices(i);
            tracks.addAudioTrack(audio.setDefaultCaptionTrackIndex(0)).setDefaultAudioTrackIndex(0);
            root.addCaptions(new AndroidPlayerProto.Root.CaptionTracks().addContent(tracks));
        }

        root.addVideoMetadata(new AndroidPlayerProto.Root.Metadata()
                .setId(info.videoId)
                .setTitle(info.title)
                .setVideoLength(info.lengthSeconds)
                .setChannelId(info.channelId)
                .setDescription(info.description)
                .addThumbnails(new AndroidPlayerProto.Root.Metadata.ThumbList().addThumbnail(
                        new AndroidPlayerProto.Root.Metadata.ThumbList.Thumb()
                                .setUrl(hqThumbnail(info.videoId)).setWidth(480).setHeight(360)))
                .setViewCount(Long.toString(info.viewCount))
                .setAuthorName(info.author)
                .setIsOwnerViewing(0)
                .setIsCrawlable(0)
                .setAllowRatings(1)
                .setIsPrivate(0)
                .setIsUnpluggedCorpus(0)
                .setIsLiveContent(0));
        root.setPbVarious69("CAA%3D");
        return root.toByteArray();
    }

    // ------------------------------------------------------------------ guide and resolve_url

    static AndroidGuideProto.BrowseNavigation guideNavigation(String browseId) {
        return new AndroidGuideProto.BrowseNavigation().addData(
                new AndroidGuideProto.BrowseNavigation.BrowseData().setBrowseId(browseId));
    }

    private static AndroidGuideProto.TextRuns guideRuns(String text) {
        return new AndroidGuideProto.TextRuns().addRun(new AndroidGuideProto.TextRuns.TextRun().setText(text));
    }

    private static AndroidGuideProto.PivotBarItem pivotItem(String identifier, String title, int icon,
                                                             boolean newContent) {
        AndroidGuideProto.PivotBarItem.PivotBarItemRenderer renderer =
                new AndroidGuideProto.PivotBarItem.PivotBarItemRenderer()
                        .setPivotIdentifier(identifier)
                        .addNavigation(guideNavigation(identifier))
                        .addTitle(guideRuns(title))
                        .addIcon(new AndroidGuideProto.PivotBarItem.PivotBarItemRenderer.IconContainer()
                                .setIconType(icon));
        if (newContent) {
            renderer.setNewContentIndicator(
                    new AndroidGuideProto.PivotBarItem.PivotBarItemRenderer.NewContent().setState(1));
        }
        return new AndroidGuideProto.PivotBarItem().addItem(renderer);
    }

    /**
     * The classic bottom bar of the 2017 apps. Older clients keep their four items.
     */
    private static AndroidGuideProto.Root.Items.PivotBarRenderer pivotBar(int clientMajorVersion) {
        AndroidGuideProto.Root.Items.PivotBarRenderer bar = new AndroidGuideProto.Root.Items.PivotBarRenderer()
                .addItems(pivotItem("FEwhat_to_watch", "Home", ICON_PIVOT_HOME, false))
                .addItems(pivotItem("FEtrending", "Trending", ICON_PIVOT_TRENDING, false))
                .addItems(pivotItem("FEsubscriptions", "Subscriptions", ICON_PIVOT_SUBSCRIPTIONS,
                        clientMajorVersion >= 14 && YouTubeAuth.signedIn()));
        if (clientMajorVersion >= 14 && YouTubeAuth.signedIn()) {
            bar.addItems(pivotItem("FEshared", tr("Inbox"), ICON_PIVOT_INBOX, false));
        }
        return bar.addItems(pivotItem("FElibrary", "Library", ICON_PIVOT_LIBRARY, false));
    }

    static byte[] guide(int clientMajorVersion) {
        AndroidGuideProto.Root root = new AndroidGuideProto.Root();
        AndroidGuideProto.GuideEntry home = new AndroidGuideProto.GuideEntry()
                .setTitle("What to Watch")
                .addIcon(new AndroidGuideProto.GuideEntry.IconContainer().setIconType(5))
                .addNavigation(guideNavigation("FEwhat_to_watch"));
        root.addItem(new AndroidGuideProto.Root.Items().addGuideSection(
                new AndroidGuideProto.Root.Items.GuideSectionRenderer().addContent(
                        new AndroidGuideProto.Root.Items.GuideSectionRenderer.Contents().addEntry(home))));

        AndroidGuideProto.Root.Items.GuideSectionRenderer best = new AndroidGuideProto.Root.Items.GuideSectionRenderer()
                .setHeader("Best of YouTube");
        // The reference server linked Music to a browse id it did not serve; FEmusic is served here.
        String[][] entries = {{"Popular on YouTube", "FEtrending"}, {"Music", "FEmusic"}};
        for (String[] entry : entries) {
            best.addContent(new AndroidGuideProto.Root.Items.GuideSectionRenderer.Contents().addEntry(
                    new AndroidGuideProto.GuideEntry().setTitle(entry[0]).addNavigation(guideNavigation(entry[1]))));
        }
        root.addItem(new AndroidGuideProto.Root.Items().addGuideSection(best));
        if (clientMajorVersion >= PIVOT_BAR_VERSION) {
            root.addItem(new AndroidGuideProto.Root.Items().addPivotBar(pivotBar(clientMajorVersion)));
        }
        return root.toByteArray();
    }

    static byte[] resolveVideo(String videoId) {
        return new AndroidResolveProto.Root().addContent(new AndroidResolveProto.Root.Contents()
                .addVideo(new AndroidResolveProto.VideoNavigation().setId(videoId))).toByteArray();
    }

    static byte[] resolveBrowse(String browseId) {
        return new AndroidResolveProto.Root().addContent(new AndroidResolveProto.Root.Contents()
                .addBrowse(new AndroidResolveProto.BrowseNavigation().setBrowseId(browseId))).toByteArray();
    }

    static byte[] resolveSearch(String query) {
        return new AndroidResolveProto.Root().addContent(new AndroidResolveProto.Root.Contents()
                .addSearch(new AndroidResolveProto.SearchNavigation().setQuery(query))).toByteArray();
    }
}
