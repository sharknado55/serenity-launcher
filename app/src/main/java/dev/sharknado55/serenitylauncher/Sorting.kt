package dev.sharknado55.serenitylauncher

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri

// Which part of the drawer an app goes in. All offline: a list of known apps, what Android says about
// an app, what it can open, and the words in its name.

/** Known apps. An entry also covers every package under it, so "com.supercell" is all of that maker's games. */
private val KNOWN: Map<String, String> = buildMap {
    fun add(category: String, packages: String) = packages.trim().split(Regex("\\s+")).forEach { put(it, category) }
    add("Chat", """
        com.whatsapp org.telegram org.thunderdog.challegram com.iMe com.discord org.thoughtcrime.securesms
        com.facebook.orca com.facebook.mlite com.viber.voip jp.naver.line.android com.tencent.mm com.kakao.talk
        com.skype.raider com.imo.android.imoim im.vector.app io.element.android com.wire com.beeper ch.threema
        com.google.android.apps.messaging com.google.android.dialer com.google.android.contacts
        com.google.android.apps.tachyon com.android.mms com.android.dialer com.android.contacts
        com.samsung.android.messaging com.samsung.android.dialer com.truecaller com.zing.zalo com.snapchat.android app.valenced
    """)
    add("Social", """
        com.instagram com.facebook.katana com.facebook.lite com.reddit com.twitter.android com.zhiliaoapp.musically
        com.ss.android.ugc com.pinterest com.tumblr com.linkedin.android org.joinmastodon.android xyz.blueskyweb.app
        com.bereal.ft com.tinder com.bumble.app co.hinge.app com.quora.android com.vkontakte.android com.sina.weibo
        com.lemon8 video.like sg.bigo.live com.clubhouse.app
    """)
    add("Games", """
        com.supercell com.king com.miniclip com.roblox com.mojang com.tencent.ig com.pubg com.dts com.activision
        com.ea.game com.ea.gp com.gameloft com.kiloo com.sybo com.innersloth com.miHoYo com.HoYoverse
        com.nianticlabs com.playrix com.outfit7 com.halfbrick com.rovio com.imangi com.chess org.lichess
        com.valvesoftware.android.steam.community com.epicgames com.google.android.play.games com.nintendo
    """)
    add("Media", """
        com.google.android.youtube com.google.android.apps.youtube com.spotify com.netflix
        com.amazon.avod.thirdpartyclient com.amazon.mp3 com.disney com.hbo com.wbd.stream com.hulu.plus
        tv.twitch.android.app com.google.android.apps.photos com.google.android.videos com.google.android.apps.podcasts
        com.soundcloud.android com.shazam.android deezer.android.app com.apple.android.music com.aspiro.tidal
        com.pandora.android com.audible.application org.videolan.vlc com.mxtech.videoplayer com.plexapp.android
        org.xbmc.kodi com.crunchyroll.crunchyroid com.lemon.lvoverseas com.adobe.lrmobile com.niksoftware.snapseed
        com.picsart.studio com.canva.editor app.mihon eu.kanade.tachiyomi xyz.jmir.tachiyomi com.oneplus.gallery com.oneplus.camera com.sec.android.app.camera
        com.sec.android.gallery3d com.miui.gallery com.coloros.gallery3d com.google.android.GoogleCamera
        com.amazon.kindle com.google.android.apps.books
    """)
    add("Daily", """
        com.google.android.apps.maps com.waze com.google.android.apps.walletnfcrel com.google.android.apps.nbu.paisa
        com.paypal com.revolut.revolut com.transferwise.android com.squareup.cash com.venmo com.binance.dev
        com.coinbase.android com.amazon.mShop in.amazon.mShop com.ebay.mobile com.alibaba com.einnovation.temu
        com.zzkko com.daraz.android com.sadapay com.nayapay com.flipkart.android com.walmart.android com.etsy.android com.shopee com.lazada.android
        com.olx com.ubercab com.careem sinet.startup.inDriver ee.mtakso.client com.lyft bykea.pk
        com.global.foodpanda com.ubercab.eats com.dd.doordash com.deliveroo.orderapp com.application.zomato
        in.swiggy.android com.mcdonalds com.booking com.airbnb.android com.agoda.mobile.consumer com.tripadvisor
        net.skyscanner com.expedia com.google.android.apps.fitness com.google.android.apps.healthdata
        com.sec.android.app.shealth com.strava com.myfitnesspal.android com.fitbit com.headspace.android com.calm.android
        com.google.android.apps.magazines flipboard.app bbc.mobile.news com.cnn.mobile.android
        com.techlogix.mobilinkcustomer pk.com.telenor com.oneplus.weather net.oneplus.weather com.coloros.weather2
        com.sec.android.daemonapp com.miui.weather2
    """)
    add("Work", """
        com.google.android.gm com.microsoft.office com.yahoo.mobile.client.android.mail ch.protonmail ch.protonmail.android
        me.proton.android com.readdle.spark net.thunderbird.android com.fsck.k9 com.samsung.android.email
        com.google.android.calendar com.google.android.keep com.google.android.apps.docs com.google.android.apps.tasks
        com.google.android.apps.meetings com.google.android.apps.classroom com.google.android.apps.translate
        com.google.android.apps.bard com.google.ar.lens com.openai.chatgpt com.anthropic.claude
        ai.perplexity.app.android com.microsoft.copilot com.deepseek.chat ai.x.grok com.microsoft.teams com.Slack
        us.zoom.videomeetings notion.id md.obsidian com.evernote com.todoist com.ticktick.task com.trello com.asana.app
        com.github.android com.dropbox.android com.adobe.reader cn.wps cn.wps.moffice_eng com.duolingo org.khanacademy.android
        com.quizlet.quizletandroid com.brainly org.coursera.android com.udemy.android com.ichi2.anki
        com.samsung.android.calendar com.samsung.android.app.notes com.oneplus.note com.coloros.note
    """)
    add("Tools", """
        com.android.settings com.android.chrome com.android.vending com.android.documentsui com.android.stk
        com.google.android.apps.nbu.files com.google.android.documentsui com.google.android.deskclock com.android.deskclock
        com.google.android.calculator com.android.calculator2 com.sec.android.app.clockpackage com.sec.android.app.popupcalculator
        com.sec.android.app.myfiles com.oneplus.deskclock com.oneplus.calculator com.oneplus.filemanager
        com.google.android.googlequicksearchbox com.google.android.apps.googleassistant com.google.android.apps.authenticator2
        com.azure.authenticator com.microsoft.emmx org.mozilla com.brave.browser com.opera com.duckduckgo.mobile.android
        com.sec.android.app.sbrowser com.sec.android.app.samsungapps org.fdroid.fdroid com.aurora.store
        app.valenced.manager moe.shizuku com.google.android.apps.subscriptions.red com.microsoft.appmanager com.ufoneselfcare
    """)
}

private fun known(pkg: String): String? {
    var name = pkg
    while (name.contains('.')) {
        KNOWN[name]?.let { return it }
        name = name.substringBeforeLast('.')
    }
    return null
}

/** What apps can open, asked once for each kind. The first kind an app answers to is its own. */
private fun able(pm: PackageManager): Map<String, String> {
    fun app(category: String) = Intent(Intent.ACTION_MAIN).addCategory(category)
    fun to(action: String, data: String) = Intent(action, Uri.parse(data))
    val kinds = listOf(
        "Chat" to listOf(to(Intent.ACTION_SENDTO, "smsto:1"), app(Intent.CATEGORY_APP_MESSAGING), to(Intent.ACTION_DIAL, "tel:1"), app(Intent.CATEGORY_APP_CONTACTS)),
        "Work" to listOf(to(Intent.ACTION_SENDTO, "mailto:a@b.c"), app(Intent.CATEGORY_APP_EMAIL), app(Intent.CATEGORY_APP_CALENDAR)),
        "Tools" to listOf(to(Intent.ACTION_VIEW, "http://"), app(Intent.CATEGORY_APP_BROWSER), app(Intent.CATEGORY_APP_MARKET), app(Intent.CATEGORY_APP_CALCULATOR), Intent("android.intent.action.SET_ALARM")),
        "Daily" to listOf(to(Intent.ACTION_VIEW, "geo:0,0"), app(Intent.CATEGORY_APP_MAPS), app("android.intent.category.APP_WEATHER")),
        "Media" to listOf(Intent("android.media.action.STILL_IMAGE_CAMERA"), app(Intent.CATEGORY_APP_GALLERY), app(Intent.CATEGORY_APP_MUSIC)),
    )
    val found = HashMap<String, String>()
    for ((category, intents) in kinds) for (intent in intents) {
        for (it in pm.queryIntentActivities(intent, 0)) found.getOrPut(it.activityInfo.packageName) { category }
    }
    return found
}

/** A short word has to stand alone, as "pay" would also be in "player". A long one may be part of a word. */
private class Clue(val category: String, whole: String, part: String) {
    val whole = whole.split(' ').toSet()
    val part = part.split(' ')
}

// In this order: "Phone Manager" is a tool before it is a phone, "Spaceflight Simulator" a game.
private val CLUES = listOf(
    Clue("Tools", "files file calc vpn apk zip torch clock timer tools tool", "calculator settings filemanager manager cleaner launcher keyboard flashlight recorder authenticator browser scanner backup compass extractor archiver nightscreen"),
    Clue("Games", "chess ludo", "game simulator"),
    Clue("Daily", "pay map maps food taxi cab ride fit news travel hotel flight flights rail shop mall gym diet", "bank wallet weather shopping delivery grocery fitness health medic pharma doctor recipe restaurant navigation booking airline airways money finance prayer quran"),
    Clue("Work", "doc docs note notes mail pdf ai edu task tasks todo office meet learn study sheets slides exam exams quiz", "calendar email classroom university college school dictionary translat document practice"),
    Clue("Media", "tv fm cam mp3 art", "music video camera gallery photo podcast radio player movie cinema stream editor paint"),
    Clue("Chat", "chat sms mms phone dialer contacts call calls", "messag messenger"),
    Clue("Social", "forum forums", "social dating"),
)

private fun words(pkg: String, label: String): String? {
    // "MyBank" and "com.my_bank" both hold the word "bank".
    val words = "$pkg $label".replace(Regex("(?<=[a-z])(?=[A-Z])"), " ").lowercase().split(Regex("[^\\p{L}\\p{N}]+")).toSet()
    val all = "$pkg $label".lowercase()
    return CLUES.firstOrNull { kind -> words.any { it in kind.whole } || kind.part.any { it in all } }?.category
}

private fun declared(info: ApplicationInfo) = when (info.category) {
    ApplicationInfo.CATEGORY_GAME -> "Games"
    ApplicationInfo.CATEGORY_SOCIAL -> "Social"
    ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_IMAGE -> "Media"
    ApplicationInfo.CATEGORY_NEWS, ApplicationInfo.CATEGORY_MAPS -> "Daily"
    ApplicationInfo.CATEGORY_ACCESSIBILITY -> "Tools"
    else -> null
}

/** Guesses for one load of the app list. */
class Sorter(pm: PackageManager) {
    private val able by lazy { able(pm) }

    @Suppress("DEPRECATION")
    fun category(info: ApplicationInfo, label: String): String {
        val pkg = info.packageName
        known(pkg)?.let { return it }
        if (info.category == ApplicationInfo.CATEGORY_GAME || info.flags and ApplicationInfo.FLAG_IS_GAME != 0) return "Games"
        // Many utilities call themselves productivity, so their own words are heard before that.
        val office = "Work".takeIf { info.category == ApplicationInfo.CATEGORY_PRODUCTIVITY }
        return able[pkg] ?: declared(info) ?: words(pkg, label) ?: office ?: "Tools"
    }
}
