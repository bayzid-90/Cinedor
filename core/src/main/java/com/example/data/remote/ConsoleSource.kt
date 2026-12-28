package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class PopupConfig(
    val enabled: Boolean,
    val id: String,
    val title: String,
    val message: String,
    val buttonText: String,
    val buttonUrl: String,
    val perks: List<String> = emptyList(),
    val price: String = "",
    val showEveryHours: Int = 24,
    val secondaryText: String = "",
    val secondaryUrl: String = "",
    val afterMinutes: Int = 20,
    val shareMessage: String = "",
    val image: String = "",
    val backdrop: String = ""
)

/**
 * Premium plans system ("premiumSystem" in the config, switched on/off in the Admin panel).
 * Free users watch up to [freeMaxQuality]p; Premium (paid code) or a friend-invite trial unlocks
 * every quality. Off = everything is unlocked for everyone.
 */
data class PremiumSystem(
    val enabled: Boolean = true,
    val freeMaxQuality: Int = 720,
    val referralDays: Int = 3,
    val price1m: String = "25",
    val price3m: String = "50",
    val price12m: String = "120",
    /** How to pay, e.g. "bKash / Nagad (Send Money): 01XXXXXXXXX". */
    val payInfo: String = "",
    val bkash: String = "01334285227",
    val nagad: String = "01334285227",
    /** WhatsApp / Telegram / Messenger link where the user sends the payment proof. */
    val contactUrl: String = "",
    /** Link put in the invite message. */
    val shareUrl: String = "https://cinedor.vercel.app"
)

/**
 * Fan Card plans ("plans" in the config, switched on/off in the Admin panel). Missing = on; off = nothing is
 * locked and nothing is for sale. It has its own switch on purpose: [PremiumSystem] also locks the older
 * app versions people still use, down to 720p.
 */
data class PlansConfig(
    val enabled: Boolean = true,
    /** Best quality without a plan. */
    val freeQuality: Int = 1080,
    /** Taka for one month; Lifetime is paid once. */
    val basic: Int = 25,
    val pro: Int = 50,
    val proMax: Int = 80,
    val lifetime: Int = 499
)

/**
 * Sign-in ("login" in the config, switched on/off in the Admin panel). Missing = off, so nothing
 * shows until the admin turns it on. Everything in the app works without an account.
 */
data class LoginConfig(
    val enabled: Boolean = false,
    val google: Boolean = true,
    val email: Boolean = true,
    /** False = people who already have an account can sign in, new ones can't be made. */
    val signup: Boolean = true,
    /** How many phones one account may be signed in on. */
    val phones: Int = 2,
    /** The "Web client ID" Firebase shows for Google sign-in; without it the Google button is hidden. */
    val googleClientId: String = ""
) {
    val googleReady: Boolean get() = enabled && google && googleClientId.endsWith(".apps.googleusercontent.com")
    val emailReady: Boolean get() = enabled && email
}

data class ConsoleConfig(
    val premium: PopupConfig?,
    val announcement: PopupConfig?,
    val maintenanceOn: Boolean,
    val maintenanceMessage: String,
    val minVersionCode: Int,
    val community: PopupConfig? = null,
    /** Accounts (sign-in); off until the Admin panel turns them on. */
    val login: LoginConfig = LoginConfig(),
    val sharePrompt: PopupConfig? = null,
    val spotlight: PopupConfig? = null,
    val ads: AdsConfig = AdsConfig(),
    /** Sponsored posters inside the Home slider ("sponsored" in the config); empty when turned off. */
    val sponsored: List<AdItem> = emptyList(),
    /** One link that opens from any poster, a few times a day ("posterLink" in the config). */
    val posterLink: PosterLinkConfig = PosterLinkConfig(),
    /** Web page where the app can be downloaded again ("updateUrl" in the config). */
    val updateUrl: String = "",
    val audioDubsOn: Boolean = true,
    val audioDubsTitle: String = "Audio & Dubs",
    /** Link of the Server 2 worker (set in the Console's config as "server2Url"). */
    val server2Url: String = "",
    /** Telegram / Facebook links shown in the app's About page ("social" in the config). */
    val social: SocialLinks = SocialLinks(),
    /** Short spoken line when a video starts ("voiceIntro" in the config). */
    val voiceIntro: VoiceIntro = VoiceIntro(),
    /** Titles the admin pinned: shown first on Home ("pinned" in the config, newest pin first). */
    val pinned: List<PinnedTitle> = emptyList(),
    /** Titles the admin put in the big poster slider on Home ("carousel" in the config). */
    val carousel: List<PinnedTitle> = emptyList(),
    /** Sections turned on/off in the Admin panel ("sections": {"music": false, ...}); missing = on. */
    val sections: Map<String, Boolean> = emptyMap(),
    /** Songs added in the Admin panel ("musicTracks"), shown first in Music. */
    val musicTracks: List<AdminTrack> = emptyList(),
    /** YouTube Data API key set in the Admin panel (charts + search for YouTube music). */
    val youtubeKey: String = "",
    /** YouTube playlists the admin added for Music ("musicPlaylists"). */
    val musicPlaylists: List<YtPlaylist> = emptyList(),
    /** OpenSubtitles.com API key (Admin panel): finds subtitles for videos that have none. */
    val openSubtitlesKey: String = "",
    val premiumSystem: PremiumSystem = PremiumSystem(),
    val plans: PlansConfig = PlansConfig()
) {
    fun sectionOn(key: String): Boolean = sections[key] ?: true
}

/** A YouTube playlist for Music: [id] is the list id (PL…, RD…, OLAK…). */
data class YtPlaylist(val title: String, val id: String, val cover: String = "")

/** A song the admin added (direct MP3/stream link). */
data class AdminTrack(val title: String, val artist: String, val cover: String, val url: String)

/** Every section the Admin panel can turn off. */
object AppSections {
    const val EXPLORE = "explore"
    const val TV = "tv"
    const val SHORTS = "shorts"
    const val MY_LIST = "myList"
    const val MUSIC = "music"
    const val COLLECTIONS = "collections"
    const val PREMIUM = "premium"
    const val DOWNLOADS = "downloads"
    const val ADULT = "adult"
    const val FEEDBACK = "feedback"
    const val AI = "ai"
    const val SPORTS = "sports"
    const val NEW_UPLOADS = "newUploads"
    const val PICKS = "picks"
    const val CONTINUE = "continueWatching"
    const val BANGLA = "banglaLatest"
    /** The falling snow of Home. */
    const val SNOW = "snow"
}

/** A title pinned from the Admin app, with its own caption line. [link] is a cinedor://item link. */
data class PinnedTitle(
    val title: String,
    val caption: String,
    val poster: String,
    val backdrop: String,
    val link: String,
    val type: String = ""
) {
    /** The title as a playable item (the same exact page the admin pinned). */
    fun toMediaItem(): com.example.data.model.MediaItem? {
        if (!link.startsWith("cinedor://item")) return null
        val uri = runCatching { android.net.Uri.parse(link) }.getOrNull() ?: return null
        val id = uri.getQueryParameter("id").orEmpty()
        if (id.isBlank()) return null
        return com.example.data.model.MediaItem(
            id = id,
            title = title.ifBlank { uri.getQueryParameter("t").orEmpty() },
            posterUrl = poster.ifBlank { uri.getQueryParameter("p").orEmpty() },
            backdropUrl = backdrop.ifBlank { poster },
            mediaType = com.example.data.model.MediaCategoryType.fromRaw(uri.getQueryParameter("type") ?: type),
            source = uri.getQueryParameter("src").orEmpty().ifBlank { "moviebox" },
            detailPath = uri.getQueryParameter("path").orEmpty(),
            description = caption
        )
    }
}

/**
 * The line Cinedor says when a video starts. [audioUrl] (an MP3 recorded or made with an AI voice)
 * sounds the most real; without it the phone's best English voice reads [text].
 */
data class VoiceIntro(
    val enabled: Boolean = true,
    val text: String = "This video is downloaded from Cinedor.vercel.app",
    val audioUrl: String = ""
)

/** Cinedor's community links (About page). Changed from the Admin panel; these are the defaults. */
data class SocialLinks(
    val telegramChannel: String = "https://t.me/cinedorbd",
    val telegramGroup: String = "https://t.me/+ZugC8jtFLA40NDQ1",
    val facebookPage: String = "https://www.facebook.com/share/14xMMKwGXhN/",
    val facebookGroup: String = "https://www.facebook.com/share/g/1HLZR9KBGH/"
)

/** One ad made in the admin app: a banner on Home or a full-screen ad before videos. */
data class PosterLinkConfig(val enabled: Boolean = false, val link: String = "", val perDay: Int = 3, val gapMinutes: Int = 10)

data class AdItem(val id: String, val type: String, val title: String, val image: String, val link: String, val enabled: Boolean)

data class AdsConfig(
    val enabled: Boolean = false,
    val items: List<AdItem> = emptyList(),
    val fullscreenEveryMinutes: Int = 10,
    val skipAfterSeconds: Int = 5
) {
    val banners get() = if (enabled) items.filter { it.type == "banner" } else emptyList()
    val fullscreens get() = if (enabled) items.filter { it.type == "fullscreen" } else emptyList()
}

/**
 * Reads the Cinedor Admin panel settings. Shared by the phone app and the Android TV app, so
 * one save in the Admin panel controls both.
 *
 * Order: our Cloudflare worker (it reads Firestore once for everybody) → Firestore itself (config/app,
 * written by the Admin app) → the settings this phone saved last → GitHub API → raw GitHub file.
 *
 * TV-only overrides: anything inside an optional "tv" object of the config replaces the
 * top-level value on the TV app only, e.g. {"tv": {"maintenance": {...}, "announcement": {...}}}.
 * The forced-update number for TV is read only from "tv.minVersionCode".
 */
object ConsoleSource {
    const val REPO = "bayzid-90/Cinedor"
    const val PATH = "console/app-config.json"
    val REFS = listOf("main", "ccr-c4b9015d-7d590g")

    /** Which app is reading the config: decides whether the "tv" overrides apply. */
    enum class Platform { PHONE, TV }

    data class Fetched(val ref: String?, val json: String)

    private fun get(url: String, accept: String? = null): String? = runCatching {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 6000
            useCaches = false
            setRequestProperty("User-Agent", "Cinedor-App")
            if (accept != null) setRequestProperty("Accept", accept)
        }
        try {
            if (c.responseCode in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    /** The worker that hands out the Admin settings and notifications, so phones don't use up Firebase's free limit. */
    const val WORKER = "https://cinedor-settings.cinedor.workers.dev"

    /** [body] is null when there is no usable answer; [exists] = the worker is there (it may only be waiting for Firebase). */
    class FromWorker(val body: String?, val exists: Boolean)

    /** Tests replace this. Gives the HTTP code (0 = no connection) and the text. */
    @Volatile var askWorker: (String) -> Pair<Int, String> = { path ->
        runCatching {
            val c = (URL(WORKER + path).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 9000
                useCaches = false
                setRequestProperty("User-Agent", "Cinedor-App")
            }
            try {
                val code = c.responseCode
                code to (if (code == 200) c.inputStream.bufferedReader().use { it.readText() } else "")
            } finally {
                c.disconnect()
            }
        }.getOrDefault(0 to "")
    }

    /** [path] is "/config" or "/notices". Call off the main thread. */
    fun worker(path: String): FromWorker {
        val (code, text) = askWorker(path)
        return FromWorker(text.takeIf { code == 200 && it.isNotBlank() }, exists = code == 200 || code == 503)
    }

    private fun isJson(s: String?) = !s.isNullOrBlank() && runCatching { JSONObject(s) }.isSuccess

    /** Settings saved from the Cinedor Admin app live in Firestore (config/app); read without login. */
    private fun firestoreConfig(): String? {
        val body = get(
            "https://firestore.googleapis.com/v1/projects/cinedor-60aac/databases/(default)/documents/config/app" +
                "?key=AIzaSyCddEpMsakf5vHeLlHuJLMPUCC50uTYOpY"
        ) ?: return null
        return runCatching {
            JSONObject(body).optJSONObject("fields")?.optJSONObject("json")?.optString("stringValue")
        }.getOrNull()?.takeIf { it.isNotBlank() && runCatching { JSONObject(it) }.isSuccess }
    }

    /** Where the last Admin settings are kept (set at app start), used when Firebase can't be reached. */
    @Volatile var cacheDir: java.io.File? = null
    private val cacheFile get() = cacheDir?.let { java.io.File(it, "console_config.json") }

    /** The Admin settings this phone saved last time (read at start, before the new ones arrive). */
    fun cachedJson(): String? = runCatching { cacheFile?.takeIf { it.exists() }?.readText() }.getOrNull()
        ?.takeIf { it.isNotBlank() && runCatching { JSONObject(it) }.isSuccess }

    /** Downloads the newest config JSON. [Fetched.ref] is the GitHub branch, or null for Firestore. */
    suspend fun fetch(): Fetched? = withContext(Dispatchers.IO) {
        val w = worker("/config")
        val newest = w.body?.takeIf { isJson(it) } ?: if (w.exists && w.body == null) null else firestoreConfig()
        newest?.let { json ->
            runCatching { cacheFile?.writeText(json) }
            return@withContext Fetched(null, json)
        }
        // Firebase busy or over its daily limit: keep using the last Admin settings this phone got
        // (pins, edits, popups…) instead of the old GitHub copy.
        runCatching { cacheFile?.takeIf { it.exists() }?.readText() }.getOrNull()
            ?.takeIf { it.isNotBlank() && runCatching { JSONObject(it) }.isSuccess }
            ?.let { return@withContext Fetched(null, it) }
        // GitHub API first (no CDN delay), then raw files as a fallback.
        REFS.firstNotNullOfOrNull { ref ->
            get("https://api.github.com/repos/$REPO/contents/$PATH?ref=$ref", "application/vnd.github.raw+json")
                ?.let { Fetched(ref, backupDefaults(it)) }
        } ?: REFS.firstNotNullOfOrNull { ref ->
            get("https://raw.githubusercontent.com/$REPO/$ref/$PATH?t=${System.currentTimeMillis() / 60000}")
                ?.let { Fetched(ref, backupDefaults(it)) }
        }
    }

    /**
     * The GitHub copy is only read when Firebase can't be reached and this phone has no saved settings.
     * It may be old: whatever it doesn't mention about the voice line, the plans and the Premium lock counts as OFF,
     * so none of them can switch itself on.
     */
    fun backupDefaults(json: String): String = runCatching {
        val o = JSONObject(json)
        for (key in listOf("premiumSystem", "plans", "voiceIntro")) {
            val part = o.optJSONObject(key) ?: JSONObject().also { o.put(key, it) }
            if (!part.has("enabled")) part.put("enabled", false)
        }
        o.toString(2)
    }.getOrDefault(json)

    /** Parses config JSON and points Server 2 / Live TV at the links set in the Admin panel. */
    fun parse(json: String, platform: Platform = Platform.PHONE): ConsoleConfig? = runCatching {
        parse(JSONObject(json), platform)
    }.getOrNull()

    fun parse(source: JSONObject, platform: Platform = Platform.PHONE): ConsoleConfig {
        val root = if (platform == Platform.TV) withTvOverrides(source) else source
        val m = root.optJSONObject("maintenance")
        // The Cinedor API ("apiUrl" + "apiKey"): when set, Cinedor 2-5 are asked through it first,
        // their own addresses following as backups. MovieBox and AniList are always asked directly.
        CinedorApi.configure(root.optString("apiUrl", ""), root.optString("apiKey", ""))
        Server2Client.baseUrl = CinedorApi.route("s2", root.optString("server2Url", ""))
        // Server 3's worker address can be changed from the Console too ("server3Url"); empty = built-in.
        Server3Client.baseUrl = CinedorApi.route("s4", root.optString("server3Url", ""))
        // (Empty = the built-in addresses.)
        Server4Client.baseUrl = CinedorApi.route("s3", root.optString("server4Url", ""))
        Server5Client.baseUrl = CinedorApi.route("rt", root.optString("server5Url", ""))
        Server6Client.baseUrl = root.optString("server6Url", "")
        Server7Client.baseUrl = root.optString("server7Url", "")
        // Servers switched on / off from the Admin panel ("serversOn"). Cinedor 4 is on unless turned off;
        // Cinedor 3 (Server 4) and Cinedor 5 stay off until the Admin panel turns them on.
        val on = root.optJSONObject("serversOn")
        Server3Client.allowed = on?.optBoolean("server3", true) ?: true
        Server4Client.allowed = on?.optBoolean("server4", false) ?: false
        Server5Client.allowed = on?.optBoolean("server5", false) ?: false
        Server6Client.allowed = on?.optBoolean("server6", true) ?: true
        Server7Client.allowed = on?.optBoolean("server7", true) ?: true
        // Servers added in the Admin app with a link and a key.
        ApiServers.configure(root.optJSONArray("apiServers"))
        CinePulseApiClient.adminBases = root.optString("server1Url", "").split(',')
            .map { it.trim().trimEnd('/') }.filter { it.startsWith("https://") }
        CinePulseApiClient.adminKey = root.optString("server1Key", "").trim()
        TvChannels.playlistUrl = root.optString("tvPlaylistUrl", "").trim()
        TvChannels.adminChannels = parseAdminChannels(root.optJSONArray("tvChannels"))
        TvChannels.overrides = parseChannelOverrides(root.optJSONArray("tvOverrides"))
        TvChannels.featured = root.optJSONObject("tvFeatured")?.takeIf { it.optBoolean("enabled", true) }?.let { f ->
            val key = f.optString("key").trim().ifBlank { TvChannels.keyOf(f.optString("name")) }
            if (key.isBlank()) null else TvChannels.Featured(key, f.optString("title").trim().take(60), f.optString("note").trim().take(80), f.optString("name").trim())
        }
        TitleEdits.update(root.optJSONObject("titleEdits"))
        Waiting.update(root.optJSONObject("waiting"))
        Ultra.update(root.optJSONObject("ultra"))
        QualityPlan.update(root.optJSONObject("quality"))
        TrueSound.update(root.optJSONObject("sounds"))
        return ConsoleConfig(
            login = root.optJSONObject("login").let { o ->
                if (o == null) LoginConfig() else LoginConfig(
                    enabled = o.optBoolean("enabled", false),
                    google = o.optBoolean("google", true),
                    email = o.optBoolean("email", true),
                    signup = o.optBoolean("signup", true),
                    phones = o.optInt("phones", 2).coerceIn(1, 10),
                    googleClientId = o.optString("googleClientId").trim()
                )
            },
            premium = popup(root.optJSONObject("premium")),
            premiumSystem = root.optJSONObject("premiumSystem").let { o ->
                if (o == null) PremiumSystem() else PremiumSystem(
                    enabled = o.optBoolean("enabled", true),
                    freeMaxQuality = o.optInt("freeMaxQuality", 720).let { if (it < 144) 720 else it },
                    referralDays = o.optInt("referralDays", 3).coerceIn(1, 365),
                    price1m = o.optString("price1m", "25").ifBlank { "25" },
                    price3m = o.optString("price3m", "50").ifBlank { "50" },
                    price12m = o.optString("price12m", "120").ifBlank { "120" },
                    payInfo = o.optString("payInfo", "").trim(),
                    bkash = o.optString("bkash", "01334285227").trim().ifBlank { "01334285227" },
                    nagad = o.optString("nagad", "01334285227").trim().ifBlank { "01334285227" },
                    contactUrl = o.optString("contactUrl", "").trim(),
                    shareUrl = o.optString("shareUrl", "").trim().ifBlank { "https://cinedor.vercel.app" }
                )
            },
            plans = root.optJSONObject("plans").let { o ->
                val d = PlansConfig()
                fun price(key: String, other: Int) = o?.optString(key).orEmpty().filter { it.isDigit() }.take(6).toIntOrNull()?.takeIf { it > 0 } ?: other
                PlansConfig(
                    enabled = o?.optBoolean("enabled", d.enabled) ?: d.enabled,
                    freeQuality = price("freeQuality", d.freeQuality).let { if (it < 360) d.freeQuality else it },
                    basic = price("basic", d.basic), pro = price("pro", d.pro), proMax = price("proMax", d.proMax), lifetime = price("lifetime", d.lifetime)
                )
            },
            announcement = popup(root.optJSONObject("announcement")),
            maintenanceOn = m?.optBoolean("enabled", false) == true,
            maintenanceMessage = m?.optString("message").orEmpty(),
            // The TV app has its own build numbers, so it only obeys "tv": {"minVersionCode": N}.
            minVersionCode = if (platform == Platform.TV) {
                source.optJSONObject("tv")?.optInt("minVersionCode", 0) ?: 0
            } else root.optInt("minVersionCode", 0),
            community = popup(root.optJSONObject("community")),
            sharePrompt = popup(root.optJSONObject("sharePrompt")),
            spotlight = popup(root.optJSONObject("spotlight")),
            ads = parseAds(root.optJSONObject("ads")),
            sponsored = parseSponsored(root.optJSONObject("sponsored")),
            posterLink = root.optJSONObject("posterLink").let { o ->
                if (o == null) PosterLinkConfig() else PosterLinkConfig(
                    enabled = o.optBoolean("enabled", false),
                    link = o.optString("link").trim(),
                    perDay = o.optInt("perDay", 3).coerceIn(0, 50),
                    // At least a minute, so the tap after the link always opens the film.
                    gapMinutes = o.optInt("gapMinutes", 10).coerceIn(1, 1440)
                )
            },
            updateUrl = root.optString("updateUrl").trim().takeIf { it.startsWith("https://") }.orEmpty(),
            audioDubsOn = root.optJSONObject("audioDubs")?.optBoolean("enabled", true) ?: true,
            audioDubsTitle = root.optJSONObject("audioDubs")?.optString("title", "Audio & Dubs") ?: "Audio & Dubs",
            server2Url = root.optString("server2Url", "").trim(),
            social = parseSocial(root.optJSONObject("social")),
            pinned = pinList(root.optJSONArray("pinned")),
            carousel = pinList(root.optJSONArray("carousel")),
            sections = root.optJSONObject("sections").let { o ->
                if (o == null) emptyMap() else buildMap { o.keys().forEach { k -> put(k, o.optBoolean(k, true)) } }
            },
            youtubeKey = root.optString("youtubeApiKey").trim(),
            openSubtitlesKey = root.optString("openSubtitlesKey").trim(),
            musicPlaylists = root.optJSONArray("musicPlaylists").let { arr ->
                if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val raw = o.optString("id").ifBlank { o.optString("url") }.trim()
                    // Accept a full link (…?list=PL…) or the bare id.
                    val id = Regex("[?&]list=([A-Za-z0-9_-]+)").find(raw)?.groupValues?.get(1) ?: raw.takeIf { Regex("^[A-Za-z0-9_-]{10,}$").matches(it) }
                    if (id.isNullOrBlank() || !o.optBoolean("enabled", true)) null
                    else YtPlaylist(o.optString("title").trim().ifBlank { "Playlist" }, id, o.optString("cover").trim())
                }
            },
            musicTracks = root.optJSONArray("musicTracks").let { arr ->
                if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val url = o.optString("url").trim()
                    val title = o.optString("title").trim()
                    if (!url.startsWith("http") || title.isBlank() || !o.optBoolean("enabled", true)) null
                    else AdminTrack(title, o.optString("artist").trim(), o.optString("cover").trim(), url)
                }
            },
            voiceIntro = root.optJSONObject("voiceIntro").let { v ->
                val d = VoiceIntro()
                if (v == null) d else VoiceIntro(
                    enabled = v.optBoolean("enabled", true),
                    text = v.optString("text").trim().ifBlank { d.text },
                    audioUrl = v.optString("audioUrl").trim().takeIf { it.startsWith("http") }.orEmpty()
                )
            }
        )
    }

    private fun pinList(arr: org.json.JSONArray?): List<PinnedTitle> =
                if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val title = o.optString("title").trim()
                    if (title.isBlank()) return@mapNotNull null
                    // "from" / "until": put there for later, or for a few days only.
                    val now = System.currentTimeMillis()
                    if (now < o.optLong("from") || o.optLong("until").let { it in 1..now }) return@mapNotNull null
                    PinnedTitle(
                        title = title,
                        caption = o.optString("caption").trim(),
                        poster = o.optString("poster").trim(),
                        backdrop = o.optString("backdrop").trim(),
                        link = o.optString("link").trim(),
                        type = o.optString("type").trim()
                    )
                }

    /** Live TV channels added one by one in the Admin panel. */
    private fun parseChannelOverrides(arr: org.json.JSONArray?): Map<String, TvChannels.ChannelOverride> {
        if (arr == null) return emptyMap()
        val out = LinkedHashMap<String, TvChannels.ChannelOverride>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val key = o.optString("key").trim().ifBlank { TvChannels.keyOf(o.optString("orig")) }
            if (key.isBlank()) continue
            out[key] = TvChannels.ChannelOverride(
                name = o.optString("name").trim(),
                url = o.optString("url").trim(),
                logo = o.optString("logo").trim(),
                hidden = o.optBoolean("hidden", false),
                referer = o.optString("referer").trim(),
                userAgent = o.optString("userAgent").trim()
            )
        }
        return out
    }

    private fun parseAdminChannels(arr: org.json.JSONArray?): List<TvChannel> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").trim()
            val url = o.optString("url").trim()
            if (name.isBlank() || !url.startsWith("http") || !o.optBoolean("enabled", true)) return@mapNotNull null
            TvChannels.adminChannel(
                name = name,
                url = url,
                logo = o.optString("logo").trim(),
                group = o.optString("group").trim(),
                referer = o.optString("referer").trim(),
                userAgent = o.optString("userAgent").trim()
            )
        }.distinctBy { it.id }
    }

    /** A blank or missing link keeps the built-in one, so the About page never shows an empty button. */
    private fun parseSocial(o: JSONObject?): SocialLinks {
        val d = SocialLinks()
        fun link(key: String, def: String) = o?.optString(key, "")?.trim()?.takeIf { it.startsWith("http") } ?: def
        return SocialLinks(
            telegramChannel = link("telegram", d.telegramChannel),
            telegramGroup = link("telegramGroup", d.telegramGroup),
            facebookPage = link("facebookPage", d.facebookPage),
            facebookGroup = link("facebookGroup", d.facebookGroup)
        )
    }

    private fun withTvOverrides(root: JSONObject): JSONObject {
        val tv = root.optJSONObject("tv") ?: return root
        val merged = JSONObject(root.toString())
        tv.keys().forEach { key -> merged.put(key, tv.get(key)) }
        return merged
    }

    private fun popup(o: JSONObject?): PopupConfig? {
        if (o == null) return null
        val perks = o.optJSONArray("perks")
        return PopupConfig(
            enabled = o.optBoolean("enabled", false) && System.currentTimeMillis() >= o.optLong("from"),
            id = o.optString("id", "default"),
            title = o.optString("title"),
            message = o.optString("message"),
            buttonText = o.optString("buttonText", "OK"),
            buttonUrl = o.optString("buttonUrl"),
            perks = if (perks == null) emptyList() else List(perks.length()) { perks.optString(it) }.filter { it.isNotBlank() },
            price = o.optString("price"),
            showEveryHours = o.optInt("showEveryHours", 24),
            secondaryText = o.optString("secondaryText"),
            secondaryUrl = o.optString("secondaryUrl"),
            afterMinutes = o.optInt("afterMinutes", 20),
            shareMessage = o.optString("shareMessage"),
            image = o.optString("image"),
            backdrop = o.optString("backdrop")
        )
    }

    private fun parseSponsored(o: JSONObject?): List<AdItem> {
        if (o == null || !o.optBoolean("enabled", false)) return emptyList()
        val arr = o.optJSONArray("items") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val a = arr.optJSONObject(i) ?: return@mapNotNull null
            AdItem(
                id = a.optString("id").ifBlank { "sp$i" },
                type = "sponsored",
                title = a.optString("title").trim(),
                image = a.optString("image").trim(),
                link = a.optString("link").trim(),
                enabled = a.optBoolean("enabled", true)
            )
        }.filter { it.enabled && it.image.startsWith("http") }
    }

    private fun parseAds(o: JSONObject?): AdsConfig {
        if (o == null) return AdsConfig()
        val arr = o.optJSONArray("items")
        val items = if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { i ->
            val a = arr.optJSONObject(i) ?: return@mapNotNull null
            AdItem(
                id = a.optString("id", "ad$i"),
                type = a.optString("type", "banner"),
                title = a.optString("title"),
                image = a.optString("image"),
                link = a.optString("link"),
                enabled = a.optBoolean("enabled", true)
            )
        }.filter { it.enabled && it.image.startsWith("http") }
        return AdsConfig(
            enabled = o.optBoolean("enabled", false),
            items = items,
            fullscreenEveryMinutes = o.optInt("fullscreenEveryMinutes", 10),
            skipAfterSeconds = o.optInt("skipAfterSeconds", 5)
        )
    }
}
