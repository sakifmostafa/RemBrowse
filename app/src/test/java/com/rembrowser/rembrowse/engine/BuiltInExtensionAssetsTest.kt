package com.rembrowser.rembrowse.engine

import com.rembrowser.rembrowse.data.ClipboardImages
import com.rembrowser.rembrowse.model.DeclaredSiteIcon
import com.rembrowser.rembrowse.model.PageZoom
import com.rembrowser.rembrowse.model.ReaderFont
import com.rembrowser.rembrowse.model.ReaderStyle
import com.rembrowser.rembrowse.model.ReaderTheme
import com.rembrowser.rembrowse.model.ReaderWidth
import com.rembrowser.rembrowse.model.ZoomChange
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The popup viewport helper ships as files in the APK's assets and is only checked by Gecko on
 * the device, where a mistake would silently leave popups unfixed. These checks catch a broken
 * package before that: the id the app installs it under, the files the manifest names, and
 * the API wiring between them.
 */
class BuiltInExtensionAssetsTest {

    private val assets = File("src/main/assets")
    private val dir = File(assets, POPUP_VIEWPORT_EXTENSION_URI.removePrefix("resource://android/assets/"))
    private val manifest by lazy { JSONObject(File(dir, "manifest.json").readText()) }

    @Test
    fun installAddress_pointsAtTheBundledFolder() {
        assertTrue(POPUP_VIEWPORT_EXTENSION_URI.startsWith("resource://android/assets/"))
        assertTrue("Gecko needs the folder's trailing slash", POPUP_VIEWPORT_EXTENSION_URI.endsWith("/"))
        assertTrue("Missing ${dir.path}", File(dir, "manifest.json").isFile)
    }

    @Test
    fun manifest_carriesTheIdTheAppInstallsItUnder() {
        assertEquals(2, manifest.getInt("manifest_version"))
        assertEquals(
            POPUP_VIEWPORT_EXTENSION_ID,
            manifest.getJSONObject("browser_specific_settings").getJSONObject("gecko").getString("id")
        )
    }

    @Test
    fun experimentApi_runsInTheExtensionProcessAndItsFilesExist() {
        val api = manifest.getJSONObject("experiment_apis").getJSONObject("popupViewport")
        val child = api.getJSONObject("child")
        assertEquals(listOf("addon_child"), child.getJSONArray("scopes").strings())
        assertEquals(listOf("popupViewport"), child.getJSONArray("paths").getJSONArray(0).strings())

        val schema = JSONArray(File(dir, api.getString("schema")).readText()).getJSONObject(0)
        assertEquals("popupViewport", schema.getString("namespace"))
        val functions = schema.getJSONArray("functions")
        assertEquals("start", functions.getJSONObject(0).getString("name"))

        val script = File(dir, child.getString("script")).readText()
        assertTrue(script.contains("this.popupViewport = class extends ExtensionAPI"))
        assertTrue(script.contains("\"document-element-inserted\""))
        assertTrue(script.contains("width=device-width"))
    }

    @Test
    fun backgroundPage_loadsTheApi_andPassesPopupSizesToTheApp() {
        val scripts = manifest.getJSONObject("background").getJSONArray("scripts").strings()
        val background = scripts.joinToString("\n") { File(dir, it).readText() }
        assertTrue(background.contains("browser.popupViewport.start()"))
        assertTrue(background.contains("browser.popupViewport.onPopupSize.addListener"))
        // The app listens under this name (WebExtension.setMessageDelegate)
        assertTrue(background.contains("const NATIVE_APP = \"${PopupContentSize.NATIVE_APP}\""))
        assertTrue(background.contains("sendNativeMessage(NATIVE_APP, { type: \"popupSize\""))
    }

    @Test
    fun manifest_asksForTheMessagingGeckoViewRequires() {
        val permissions = manifest.getJSONArray("permissions").strings()
        assertTrue("nativeMessaging" in permissions)
        assertTrue("geckoViewAddons" in permissions)
    }

    @Test
    fun schema_declaresTheSizeEvent() {
        val api = manifest.getJSONObject("experiment_apis").getJSONObject("popupViewport")
        val schema = JSONArray(File(dir, api.getString("schema")).readText()).getJSONObject(0)
        val event = schema.getJSONArray("events").getJSONObject(0)
        assertEquals("onPopupSize", event.getString("name"))
        val properties = event.getJSONArray("parameters").getJSONObject(0).getJSONObject("properties")
        assertEquals(
            setOf("extensionId", "width", "height", "viewportWidth", "viewportHeight"),
            properties.keys().asSequence().toSet()
        )
        // A popup with its own viewport tag reports no viewport
        assertTrue(properties.getJSONObject("viewportWidth").getBoolean("optional"))
        assertTrue(properties.getJSONObject("viewportHeight").getBoolean("optional"))
        val script = File(dir, api.getJSONObject("child").getString("script")).readText()
        assertTrue(script.contains("onPopupSize: new ExtensionCommon.EventManager"))
        // The viewport goes out under the names PopupContentSize reads
        assertTrue(script.contains("report.viewportWidth = viewport.width"))
        assertTrue(script.contains("report.viewportHeight = viewport.height"))
    }

    @Test
    fun popupHelper_versionWasBumpedSoInstalledCopiesUpdate() {
        // Versions already shipped: an installed copy of the same version keeps its old script
        assertFalse(manifest.getString("version") in listOf("1.0.0", "1.1.0"))
    }

    private fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }

    // --- Reader view ---

    private val readerDir = File(assets, READER_VIEW_EXTENSION_URI.removePrefix("resource://android/assets/"))
    private val readerManifest by lazy { JSONObject(File(readerDir, "manifest.json").readText()) }

    @Test
    fun readerView_isBundledUnderItsId_withEveryFileItNames() {
        assertTrue(READER_VIEW_EXTENSION_URI.endsWith("/"))
        assertEquals(
            READER_VIEW_EXTENSION_ID,
            readerManifest.getJSONObject("browser_specific_settings").getJSONObject("gecko").getString("id")
        )
        val api = readerManifest.getJSONObject("experiment_apis").getJSONObject("articleParser")
        val content = readerManifest.getJSONArray("content_scripts").getJSONObject(0)
        val named = content.getJSONArray("js").strings() +
            readerManifest.getJSONObject("background").getJSONArray("scripts").strings() +
            listOf(api.getString("schema"), api.getJSONObject("child").getString("script"))
        named.forEach { assertTrue("Missing $it", File(readerDir, it).isFile) }
        assertEquals("Frames have no reader", false, content.optBoolean("all_frames"))
        assertTrue(File(readerDir, "reader.js").readText().contains("const NATIVE_APP = \"$READER_VIEW_NATIVE_APP\""))
    }

    @Test
    fun readerView_buildsArticlesWithoutMarkupStrings() {
        // The article reaches the page only as elements made one by one from the list in sanitize.js
        val scripts = listOf("reader.js", "sanitize.js", "style.js").map { File(readerDir, it).readText() }
        listOf("innerHTML", "outerHTML", "insertAdjacentHTML", "document.write", "importNode").forEach { way ->
            scripts.forEach { assertFalse(way, it.contains(way)) }
        }
    }

    @Test
    fun readerView_loadsPicturesByThePagesOwnRules() {
        val sanitize = File(readerDir, "sanitize.js").readText()
        // An address the script sets itself is loaded with the extension's rights; a copy's isn't
        assertTrue(sanitize.contains("from.ownerDocument.createElementNS(HTML_NS, \"img\")"))
        assertTrue(sanitize.contains("return img.cloneNode();"))
        assertTrue(Regex("""img: \[[^]]*"referrerpolicy", "crossorigin"]""").containsMatchIn(sanitize))
        assertTrue(Regex("""a: \[[^]]*"referrerpolicy"]""").containsMatchIn(sanitize))
        assertTrue(sanitize.contains("[\"noopener\", \"noreferrer\"]"))
    }

    @Test
    fun readerView_isClosedToThePage_andGivesItItsViewportBack() {
        val reader = File(readerDir, "reader.js").readText()
        assertTrue(reader.contains("attachShadow({ mode: \"closed\" })"))
        assertTrue(reader.contains("!belongsInArticle(node)"))
        assertTrue(reader.contains("media.pause()"))
        // The page's own viewport before the tag goes: the engine doesn't look for it again
        val restored = reader.indexOf("viewport.content = own ? own.content : \"\"")
        assertTrue(restored in 0 until reader.indexOf("viewport.remove()"))
        // Its links are found by Ctrl+click all the same
        assertTrue(File(pageMenuDir, "pageMenu.js").readText().contains("event.explicitOriginalTarget"))
    }

    @Test
    fun readerView_isInThePagesBody_whereTheEngineTranslates() {
        val reader = File(readerDir, "reader.js").readText()
        assertTrue(reader.contains("document.body.append(host)"))
        // With a language of its own, a translated page's article would be left out
        assertFalse(reader.contains(".lang ="))
        assertFalse(File(readerDir, "articleParser.js").readText().contains("lang"))
    }

    @Test
    fun readerView_keepsThePagesHandsOffTheArticle() {
        val reader = File(readerDir, "reader.js").readText()
        val kept = Regex("KEPT_FROM_PAGE = \\[([^]]*)]").find(reader)!!.groupValues[1]
        assertTrue(reader.contains("window.addEventListener(type, keepFromPage, { capture: true, passive: type !== \"click\", signal: doors.signal })"))
        assertTrue("Only while the article is open", reader.contains("doors.abort()"))
        assertTrue("What the page does of itself goes on", reader.contains("if (!event.isTrusted) {"))
        // What our own scripts listen to in the page, they must hear of before the reader stops it
        listOf(File(pageMenuDir, "pageMenu.js"), File(assets, "extensions/page_zoom/zoomWheel.js")).forEach { file ->
            assertTrue(file.resolveSibling("manifest.json").readText().contains("\"run_at\": \"document_start\""))
            file.readText().split("window.addEventListener(").drop(1).forEach { listener ->
                val type = listener.substringAfter('"').substringBefore('"')
                if ("\"$type\"" in kept) assertTrue("$type in ${file.name}", listener.contains("capture: true"))
            }
        }
        assertTrue(reader.contains("guard.observe(host, { attributes: true, attributeFilter: BARRIERS })"))
    }

    @Test
    fun readerView_hidesThePageAsTheUser_whomNoRuleOfThePageOutweighs() {
        val background = File(readerDir, "background.js").readText()
        val sheet = Regex("""PAGE_SHEET = \{ file: "([^"]+)", cssOrigin: "user", runAt: "document_start" }""").find(background)!!.groupValues[1]
        assertTrue(background.contains("browser.tabs.insertCSS(tab.id, PAGE_SHEET)"))
        assertTrue(background.contains("browser.tabs.removeCSS(tab.id, PAGE_SHEET)"))
        val permissions = JSONObject(File(readerDir, "manifest.json").readText()).getJSONArray("permissions")
        assertTrue("Without them no sheet is added", (0 until permissions.length()).map(permissions::getString).containsAll(listOf("http://*/*", "https://*/*")))

        val rules = File(readerDir, sheet).readText().substringAfter("*/").substringAfter("*/").lines().map(String::trim)
        assertEquals("Does nothing until the article is in the page", 1, rules.count { it.startsWith(":root") })
        assertTrue(":root:has(> body > rembrowse-reader) {" in rules)
        val declarations = rules.filter { Regex("[a-z-]+: .*;").matches(it) }
        assertTrue(declarations.isNotEmpty())
        declarations.forEach { assertTrue(it, it.endsWith(" !important;")) }
        val reader = File(readerDir, "reader.js").readText()
        assertTrue("--rembrowse-reader: shown !important;" in rules)
        assertTrue("The article never lies over a page still in sight", reader.contains("!getComputedStyle(document.documentElement).getPropertyValue(\"--rembrowse-reader\")"))
        assertTrue("A copy the page made would hide it", reader.contains("document.querySelectorAll(\"rembrowse-reader\").forEach(copy => copy.remove())"))
    }

    @Test
    fun readerView_neverWaitsForEver() {
        val parser = File(readerDir, "articleParser.js").readText()
        val limit = Regex("MAX_PARSE_MS = (\\d+)").find(parser)!!.groupValues[1].toInt()
        assertTrue(parser.contains("worker.terminate()"))
        val reader = File(readerDir, "reader.js").readText()
        val wait = Regex("MAX_WAIT_MS = (\\d+)").find(reader)!!.groupValues[1].toInt()
        assertTrue("The extractor's own limit comes first", limit < wait)
        // The look at the page waits for idle time, though a page that is always busy gets one too
        val busy = Regex("LONGEST_BUSY = (\\d+)").find(reader)!!.groupValues[1].toInt()
        assertTrue("Not while the page is still loading", busy >= 5000)
        assertTrue(reader.contains("{ timeout: LONGEST_BUSY }"))
        assertTrue(reader.contains("isProbablyReaderable(FIRST_PARAGRAPHS)"))
    }

    @Test
    fun readerView_licenceIsInTheApp() {
        assertTrue(File(assets, "licenses/THIRD-PARTY-NOTICES.txt").readText().contains("readability-readerable.js"))
        assertTrue(File(readerDir, "readability-readerable.js").readText().contains("Licensed under the Apache License"))
    }

    @Test
    fun readerView_knowsEveryLookTheAppSends() {
        val style = File(readerDir, "style.js").readText()
        val names = ReaderTheme.entries + ReaderFont.entries + ReaderWidth.entries
        names.forEach { assertTrue(it.name, style.contains("\"${it.name.lowercase()}\"")) }
        val sizes = Regex("""SIZES = \{ min: (\d+), max: (\d+) }""").find(style)!!.groupValues.drop(1).map(String::toInt)
        assertTrue(ReaderStyle.SIZES.all { it in sizes[0]..sizes[1] })
        assertEquals("sepia", GeckoReaderView.styleMessage(ReaderStyle(theme = ReaderTheme.SEPIA)).getString("theme"))
    }

    // --- Page zoom ---

    private val pageZoomDir = File(assets, PAGE_ZOOM_EXTENSION_URI.removePrefix("resource://android/assets/"))
    private val pageZoomManifest by lazy { JSONObject(File(pageZoomDir, "manifest.json").readText()) }

    @Test
    fun pageZoom_isBundledUnderItsId_andMayReachTheApp() {
        assertTrue(PAGE_ZOOM_EXTENSION_URI.endsWith("/"))
        assertEquals(
            PAGE_ZOOM_EXTENSION_ID,
            pageZoomManifest.getJSONObject("browser_specific_settings").getJSONObject("gecko").getString("id")
        )
        assertEquals(
            setOf("nativeMessaging", "nativeMessagingFromContent", "geckoViewAddons"),
            pageZoomManifest.getJSONArray("permissions").strings().toSet()
        )
        val background = File(pageZoomDir, pageZoomManifest.getJSONObject("background").getJSONArray("scripts").getString(0)).readText()
        val wheel = File(pageZoomDir, pageZoomManifest.getJSONArray("content_scripts").getJSONObject(0).getJSONArray("js").getString(0)).readText()
        listOf(background, wheel).forEach { assertTrue(it.contains("const NATIVE_APP = \"$PAGE_ZOOM_NATIVE_APP\"")) }
        assertTrue("A page that uses the wheel itself keeps it", wheel.contains("event.defaultPrevented"))
        assertTrue("Scrolling never waits for the script", wheel.contains("passive: true"))
    }

    @Test
    fun pageZoom_takesTheLevelsTheAppSends() {
        val api = pageZoomManifest.getJSONObject("experiment_apis").getJSONObject("pageZoom")
        val parent = api.getJSONObject("parent")
        assertEquals(listOf("addon_parent"), parent.getJSONArray("scopes").strings())
        assertTrue(File(pageZoomDir, parent.getString("script")).readText().contains("this.pageZoom = class extends ExtensionAPI"))
        val function = JSONArray(File(pageZoomDir, api.getString("schema")).readText())
            .getJSONObject(0).getJSONArray("functions").getJSONObject(0)
        val levels = function.getJSONArray("parameters").getJSONObject(0).getJSONObject("properties")
        val sent = GeckoPageZoom.levelsMessage(100, mapOf("example.com" to 150), mapOf("other.org" to 80))
        assertEquals(levels.keys().asSequence().toSet(), sent.keys().asSequence().toSet())
        assertEquals(150, sent.getJSONObject("sites").getInt("example.com"))
        assertEquals(80, sent.getJSONObject("privateSites").getInt("other.org"))
        assertTrue(File(pageZoomDir, parent.getString("script")).readText().contains("usePrivateBrowsing ? privateSites.get(host)"))
        // Every level there is passes the schema, which refuses the whole message otherwise
        val range = levels.getJSONObject("standard").let { it.getInt("minimum")..it.getInt("maximum") }
        assertTrue(PageZoom.LEVELS.all { it in range })
    }

    @Test
    fun pageZoom_wheelMessagesAreRecognised() {
        fun message(type: String, larger: Boolean) = JSONObject().put("type", type).put("larger", larger)
        assertEquals(ZoomChange.LARGER, GeckoPageZoom.wheelZoom(message("zoomWheel", true)))
        assertEquals(ZoomChange.SMALLER, GeckoPageZoom.wheelZoom(message("zoomWheel", false)))
        assertNull(GeckoPageZoom.wheelZoom(message("pageMenu", true)))
        assertNull(GeckoPageZoom.wheelZoom("zoomWheel"))
    }

    // --- Open links beside ---

    private val linksBesideDir = File(assets, LINKS_BESIDE_EXTENSION_URI.removePrefix("resource://android/assets/"))
    private val linksBesideManifest by lazy { JSONObject(File(linksBesideDir, "manifest.json").readText()) }

    @Test
    fun linksBeside_isBundledUnderItsId_andPutsNothingIntoPagesByItself() {
        assertTrue(LINKS_BESIDE_EXTENSION_URI.endsWith("/"))
        assertEquals(
            LINKS_BESIDE_EXTENSION_ID,
            linksBesideManifest.getJSONObject("browser_specific_settings").getJSONObject("gecko").getString("id")
        )
        // Nobody who doesn't use this has any of it in a page: no content script, and no page of its own
        assertFalse(linksBesideManifest.has("content_scripts") || linksBesideManifest.has("background"))
        assertEquals(listOf("geckoViewAddons"), linksBesideManifest.getJSONArray("permissions").strings())
    }

    @Test
    fun linksBeside_startsWithTheEngine_andGoesByTheAppsNames() {
        val api = linksBesideManifest.getJSONObject("experiment_apis").getJSONObject("linksBeside")
        assertEquals("linksBeside", JSONArray(File(linksBesideDir, api.getString("schema")).readText()).getJSONObject(0).getString("namespace"))
        val parent = api.getJSONObject("parent")
        assertEquals(listOf("addon_parent"), parent.getJSONArray("scopes").strings())
        assertEquals("Else it would wait for a page of its own", listOf("startup"), parent.getJSONArray("events").strings())
        val script = File(linksBesideDir, parent.getString("script")).readText()
        assertTrue(script.contains("this.linksBeside = class extends ExtensionAPI"))
        assertTrue(script.contains("registerListener(this, \"$LINKS_BESIDE_TABS\")"))
        assertTrue(script.contains("sendRequest(\"$LINKS_BESIDE_READY\")"))

        // The engine makes the names of the two classes from this one
        val actor = Regex("ACTOR = \"(\\w+)\"").find(script)!!.groupValues[1]
        val (child, browser) = listOf("Child", "Parent").map { side ->
            assertTrue(script.contains("script(\"$actor$side.sys.mjs\")"))
            File(linksBesideDir, "$actor$side.sys.mjs").readText().also { assertTrue(it.contains("export class $actor$side extends JSWindowActor$side")) }
        }
        val key = Regex("TABS = \"([^\"]+)\"")
        assertEquals("Both sides read the same list of tabs", key.find(script)!!.value, key.find(child)!!.value)
        assertTrue(browser.contains("sendRequestForResult(\"$LINK_CLICKED\", { url: uri.spec })"))
    }

    @Test
    fun linksBeside_versionWasBumpedSoInstalledCopiesUpdate() {
        // Versions already built: an installed copy of the same version keeps its old scripts
        assertFalse(linksBesideManifest.getString("version") in listOf("1.0.0"))
    }

    // --- The page menu helper ---

    private val pageMenuDir = File(assets, PAGE_MENU_EXTENSION_URI.removePrefix("resource://android/assets/"))
    private val pageMenuManifest by lazy { JSONObject(File(pageMenuDir, "manifest.json").readText()) }

    @Test
    fun pageMenu_isBundledUnderTheIdTheAppInstallsItUnder() {
        assertTrue(PAGE_MENU_EXTENSION_URI.endsWith("/"))
        assertEquals(2, pageMenuManifest.getInt("manifest_version"))
        assertEquals(
            PAGE_MENU_EXTENSION_ID,
            pageMenuManifest.getJSONObject("browser_specific_settings").getJSONObject("gecko").getString("id")
        )
    }

    @Test
    fun pageMenu_contentScriptRunsInEveryFrame_andMayMessageTheApp() {
        val permissions = pageMenuManifest.getJSONArray("permissions").strings()
        // GeckoView only lets a content script message the app with this permission
        assertTrue("nativeMessagingFromContent" in permissions)
        assertTrue("nativeMessaging" in permissions)
        assertTrue("geckoViewAddons" in permissions)

        val script = pageMenuManifest.getJSONArray("content_scripts").getJSONObject(0)
        assertEquals(listOf("<all_urls>"), script.getJSONArray("matches").strings())
        assertTrue(script.getBoolean("all_frames"))
        val source = script.getJSONArray("js").strings().joinToString("\n") { File(pageMenuDir, it).readText() }
        assertTrue(source.contains("const NATIVE_APP = \"$PAGE_MENU_NATIVE_APP\""))
        assertTrue(source.contains("addEventListener(\"contextmenu\""))
        // Asked for only once the page and GeckoView have both had their say
        assertTrue(source.contains("event.defaultPrevented"))
        assertTrue(source.contains("sendNativeMessage(NATIVE_APP, { type: \"pageMenu\" })"))
    }

    @Test
    fun pageMenu_messagesAreRecognised() {
        assertTrue(GeckoBrowserEngine.isPageMenuMessage(JSONObject().put("type", "pageMenu")))
        assertTrue(!GeckoBrowserEngine.isPageMenuMessage(JSONObject().put("type", "popupSize")))
        assertTrue(!GeckoBrowserEngine.isPageMenuMessage("pageMenu"))
    }

    @Test
    fun pageMenu_scriptOpensCtrlAndMiddleClickedLinksThroughTheApp() {
        val script = pageMenuManifest.getJSONArray("content_scripts").getJSONObject(0)
        val source = script.getJSONArray("js").strings().joinToString("\n") { File(pageMenuDir, it).readText() }
        assertTrue(source.contains("addEventListener(\"click\""))
        assertTrue(source.contains("addEventListener(\"auxclick\""))
        assertTrue("A page must not be able to fake the click", source.contains("event.isTrusted"))
        assertTrue("A page that handled the click keeps it", source.contains("event.defaultPrevented"))
        assertTrue(source.contains("type: \"openLink\""))
        // Capturing, so a page that only stops the click (or a right click) from bubbling still gets
        // the tab (or the menu)
        assertEquals(4, Regex("""\}, \{ capture: true \}\);""").findAll(source).count())
    }

    @Test
    fun pageMenu_versionWasBumpedSoInstalledCopiesUpdate() {
        // Versions already shipped: an installed copy of the same version keeps its old script
        assertFalse(pageMenuManifest.getString("version") in listOf("1.0.0", "1.1.0", "1.2.0", "1.2.1", "1.3.0", "1.4.0", "1.4.1", "1.4.2", "1.4.3"))
    }

    @Test
    fun pageMenu_scriptTellsOfAClickOnALinkToAnotherHost_beforeThePageHearsOfIt() {
        val told = pageMenuSource.substringBefore("type: \"linkClick\"").substringAfterLast("window.addEventListener(\"click\"")
        assertTrue("A page must not be able to fake the click", told.contains("!event.isTrusted"))
        assertTrue("Not one that opens a new tab", told.contains("event.ctrlKey || event.shiftKey"))
        assertTrue(told.contains("new URL(url).host === location.host"))
        assertFalse("The load may begin right after the click", told.contains("setTimeout"))
        val message = JSONObject().put("type", "linkClick").put("url", "https://news.example/")
        assertEquals("https://news.example/", GeckoBrowserEngine.clickedLink(message))
        assertEquals(null, GeckoBrowserEngine.clickedLink(JSONObject().put("type", "openLink").put("url", "https://news.example/")))
        assertEquals(null, GeckoBrowserEngine.clickedLink(JSONObject().put("type", "linkClick")))
        assertEquals(null, GeckoBrowserEngine.clickedLink("linkClick"))
        assertEquals("A click is no request for a new tab", null, GeckoBrowserEngine.linkOpenRequest(message))
    }

    @Test
    fun pageMenu_scriptSaysAtEachTouchStartWhatCanScrollSideways() {
        val source = pageMenuSource
        assertTrue(source.contains("\"touchstart\""))
        assertTrue("A page must not be able to fake the touch", source.contains("!event.isTrusted"))
        // Passive, so the page's own scrolling never waits for it
        assertTrue(source.contains("{ capture: true, passive: true }"))
        assertTrue(source.contains("overscrollBehaviorX"))
        // With where the touch started, in the view's pixels, so the app can tell whose word it is
        assertTrue(source.contains("sendNativeMessage(NATIVE_APP, { type: \"sideScroll\", left, right, x, y })"))
        assertTrue(source.contains("window.visualViewport"))
        assertTrue(source.contains("window.devicePixelRatio"))
        assertTrue("Only the top page: a frame's places are its own", source.contains("if (window === window.top)"))
        // Rows that scroll from their right: right to left, reversed flex rows, a right to left body
        assertTrue(source.contains("row-reverse"))
        assertTrue(source.contains("document.body ? getComputedStyle(document.body)"))
        assertFalse("Asking must not scroll anything", Regex("""scrollLeft\s*[-+]?=(?!=)""").containsMatchIn(source))
    }

    @Test
    fun pageSides_readsTheSideScrollMessage_only() {
        val message = JSONObject().put("type", "sideScroll").put("left", true).put("right", false)
            .put("x", 812.5).put("y", 40)
        assertEquals(
            PageSides(keepsLeft = true, keepsRight = false, x = 812.5f, y = 40f),
            GeckoBrowserEngine.pageSides(message)
        )
        assertNull("Not a place", GeckoBrowserEngine.pageSides(JSONObject(message.toString()).put("x", "812")))
        assertNull(GeckoBrowserEngine.pageSides(JSONObject(message.toString()).apply { remove("y") }))
        assertNull(GeckoBrowserEngine.pageSides(JSONObject(message.toString()).put("type", "pageMenu")))
        assertNull("Not a yes or no", GeckoBrowserEngine.pageSides(JSONObject(message.toString()).put("left", "true")))
        assertNull(GeckoBrowserEngine.pageSides(JSONObject().put("type", "sideScroll").put("left", true)))
        assertNull(GeckoBrowserEngine.pageSides("sideScroll"))
        assertFalse(GeckoBrowserEngine.isPageMenuMessage(message))
        assertNull(GeckoBrowserEngine.linkOpenRequest(message))
    }

    private val pageMenuSource by lazy {
        val script = pageMenuManifest.getJSONArray("content_scripts").getJSONObject(0)
        script.getJSONArray("js").strings().joinToString("\n") { File(pageMenuDir, it).readText() }
    }

    @Test
    fun pageMenu_scriptCopiesAPagesPngThroughTheApp() {
        val source = pageMenuSource
        // The page's own Clipboard.prototype.write is replaced, and anything but a PNG goes on to
        // the engine's own method, read through the Xray (never one the page or an older copy of
        // the script left there)
        assertTrue(source.contains("}, page.Clipboard.prototype, { defineAs: \"write\" });"))
        assertTrue(source.contains("const engineWrite = window.Clipboard.prototype.write;"))
        assertTrue(source.contains("return Reflect.apply(engineWrite, this, args);"))
        // Only for the page's own clipboard: the engine answers a call on anything else
        assertTrue(source.contains("this === window.navigator.clipboard ? pngItem(args[0]) : null"))
        assertTrue(source.contains("const PNG = \"image/png\";"))
        assertTrue(source.contains("sendNativeMessage(NATIVE_APP, { type: \"copyImage\", data })"))
        // The same limit as the app's
        assertTrue(source.contains("const MAX_IMAGE_BYTES = 20 * 1024 * 1024;"))
        assertEquals(20 * 1024 * 1024, ClipboardImages.PAGE_IMAGE_MAX_BYTES)
    }

    @Test
    fun pageMenu_takesThePagesPromiseAndErrorBeforeThePageRuns() {
        val source = pageMenuSource
        // At the top of the script (document_start), and never read from the page again: a page
        // that replaces its Promise later must not be handed what settles the copy
        assertTrue(source.contains("\nconst PagePromise = page.Promise;\n"))
        assertTrue(source.contains("\nconst PageDOMException = page.DOMException;\n"))
        assertEquals(1, Regex("""page\.Promise\b""").findAll(source).count())
        assertEquals(1, Regex("""page\.DOMException\b""").findAll(source).count())
        // What the page's promise is given only passes the outcome on; it can't start a copy
        val executor = source.substringAfter("return new PagePromise(exportFunction((resolve, reject) => {")
            .substringBefore("}, page));")
        assertTrue(executor.trimStart().startsWith("done.then("))
        assertFalse(executor.contains("copyPng"))
    }

    @Test
    fun pageMenu_onlyAWriteTheUserJustAskedFor_startsACopy_oneAtATime() {
        val source = pageMenuSource
        val write = source.substringAfter("exportFunction(function write(").substringBefore("}, page.Clipboard.prototype")
        // Checked as the page calls, through the Xray (which the page can't change), then the copy
        // starts there and then, with nothing waited for before it
        assertTrue(write.contains("const activation = window.navigator.userActivation;"))
        val check = write.indexOf("if (!activation || !activation.isActive) {")
        val busy = write.indexOf("if (copying) {")
        val start = write.indexOf("return pagePromise(copyPng(item));")
        assertTrue(check >= 0 && check < busy && busy < start)
        assertFalse(write.contains("await"))
        // Nowhere else starts one, and the copy is marked as running before its first wait
        assertEquals(2, Regex("""copyPng\(""").findAll(source).count())
        assertTrue(source.contains("async function copyPng(item) {\n  copying = true;\n"))
    }

    private fun copyImage(data: Any?, type: Any? = "copyImage"): JSONObject =
        JSONObject().apply {
            if (type != null) put("type", type)
            if (data != null) put("data", data)
        }

    @Test
    fun pageImageCopyData_handsTheBase64On_undecoded() {
        val message = copyImage("iVBORw0KGgo=")
        assertTrue(GeckoBrowserEngine.isPageImageCopy(message))
        assertEquals("iVBORw0KGgo=", GeckoBrowserEngine.pageImageCopyData(message))
        // Not taken for the other messages
        assertFalse(GeckoBrowserEngine.isPageMenuMessage(message))
        assertNull(GeckoBrowserEngine.linkOpenRequest(message))
    }

    @Test
    fun pageImageCopyData_refusesMissingOrTooLongData() {
        assertNull("empty", GeckoBrowserEngine.pageImageCopyData(copyImage("")))
        assertNull("no data", GeckoBrowserEngine.pageImageCopyData(copyImage(null)))
        assertNull("not a string", GeckoBrowserEngine.pageImageCopyData(copyImage(JSONArray().put(1))))
        // 20 MB in base64, and not a character more
        val longest = "A".repeat(ClipboardImages.PAGE_IMAGE_MAX_BASE64)
        assertEquals(longest.length, GeckoBrowserEngine.pageImageCopyData(copyImage(longest))?.length)
        assertNull(GeckoBrowserEngine.pageImageCopyData(copyImage(longest + "A")))
    }

    @Test
    fun pageImageCopyData_refusesTheWrongTypeAndNonObjectMessages() {
        val data = "iVBORw0KGgo="
        assertNull(GeckoBrowserEngine.pageImageCopyData(copyImage(data, type = "pageMenu")))
        assertNull(GeckoBrowserEngine.pageImageCopyData(copyImage(data, type = null)))
        assertNull(GeckoBrowserEngine.pageImageCopyData(data))
        assertNull(GeckoBrowserEngine.pageImageCopyData(null))
        assertFalse(GeckoBrowserEngine.isPageImageCopy(JSONArray().put("copyImage")))
    }

    @Test
    fun pageMenu_scriptSendsTheTopPagesDeclaredIcons_whenTheyChange() {
        val source = pageMenuSource
        assertTrue(source.contains("sendNativeMessage(NATIVE_APP, { type: \"siteIcons\", icons })"))
        // A frame's icons are another site's
        assertTrue(source.contains("if (window !== window.top || !/^https?:\$/.test(location.protocol)) {"))
        assertTrue(source.contains("const ICON_RELS = [\"icon\", \"apple-touch-icon\", \"apple-touch-icon-precomposed\"];"))
        // Web addresses only, as the page resolves them
        assertTrue(source.contains("!/^https?:/i.test(href)"))
        // Again when the page changes them, at most once a second, and only when they changed
        assertTrue(source.contains("attributeFilter: [\"href\", \"rel\", \"sizes\", \"type\"]"))
        assertTrue(source.contains("const ICON_WAIT_MS = 1000;"))
        assertTrue(source.contains("if (icons.length === 0 || sent === sentIcons) {"))
        // An icon for the other colour scheme is left out
        assertTrue(source.contains("if (found && media && !window.matchMedia(media).matches) {"))
        // A send the app wasn't listening for yet is tried again, a few times
        assertTrue(source.contains("const ICON_RETRIES = 3;"))
        assertTrue(source.contains("if (iconRetries < ICON_RETRIES && !iconTimer) {"))
    }

    private fun siteIcons(vararg icons: JSONObject, type: Any? = "siteIcons"): JSONObject =
        JSONObject().apply {
            if (type != null) put("type", type)
            put("icons", JSONArray().apply { icons.forEach { put(it) } })
        }

    private fun link(href: Any?, rel: Any? = "icon", sizes: Any? = null, linkType: Any? = null): JSONObject =
        JSONObject().apply {
            if (href != null) put("href", href)
            if (rel != null) put("rel", rel)
            if (sizes != null) put("sizes", sizes)
            if (linkType != null) put("type", linkType)
        }

    @Test
    fun declaredSiteIcons_readsIconsAndTouchIcons_withTheirSizes() {
        val icons = GeckoBrowserEngine.declaredSiteIcons(
            siteIcons(
                link("https://discord.com/assets/favicon.ico"),
                link("https://discord.com/apple.png", rel = "apple-touch-icon", sizes = "180x180"),
                link("https://cdn.example/icon-192.png", sizes = "192x192 any", linkType = "image/png")
            ),
            pageUrl = "https://discord.com/channels/@me",
            isTopLevel = true
        )
        assertEquals(
            listOf(
                DeclaredSiteIcon("https://discord.com/assets/favicon.ico"),
                DeclaredSiteIcon("https://discord.com/apple.png", isTouchIcon = true, sizes = listOf(180)),
                DeclaredSiteIcon("https://cdn.example/icon-192.png", sizes = listOf(192))
            ),
            icons
        )
    }

    @Test
    fun declaredSiteIcons_onlyFromTheTopPage_ofAWebPage_inTheRightMessage() {
        val message = siteIcons(link("https://a.example/i.png"))
        assertEquals(1, GeckoBrowserEngine.declaredSiteIcons(message, "https://a.example/", true)?.size)
        assertNull("A frame's icons", GeckoBrowserEngine.declaredSiteIcons(message, "https://a.example/", false))
        assertNull(GeckoBrowserEngine.declaredSiteIcons(message, "about:blank", true))
        assertNull(GeckoBrowserEngine.declaredSiteIcons(message, "moz-extension://abc/page.html", true))
        assertNull(GeckoBrowserEngine.declaredSiteIcons(message, null, true))
        assertNull(GeckoBrowserEngine.declaredSiteIcons(siteIcons(link("https://a.example/i.png"), type = "pageMenu"), "https://a.example/", true))
        assertNull(GeckoBrowserEngine.declaredSiteIcons("siteIcons", "https://a.example/", true))
        assertNull(GeckoBrowserEngine.declaredSiteIcons(JSONObject().put("type", "siteIcons"), "https://a.example/", true))
        // Not taken for the other messages
        assertFalse(GeckoBrowserEngine.isPageMenuMessage(message))
        assertNull(GeckoBrowserEngine.linkOpenRequest(message))
        assertNull(GeckoBrowserEngine.pageImageCopyData(message))
    }

    @Test
    fun declaredSiteIcons_leavesOutWhatRemBrowseWontFetchOrCantDecode() {
        val icons = GeckoBrowserEngine.declaredSiteIcons(
            siteIcons(
                link("https://a.example/ok.png"),
                link("https://a.example/vector.svg"),
                link("https://a.example/vector", linkType = "image/svg+xml"),
                link("data:image/png;base64,iVBORw0KGgo="),
                link("javascript:alert(1)"),
                link("ftp://a.example/i.png"),
                link("https://a.example/mask.png", rel = "mask-icon"),
                link("https://a.example/no-rel.png", rel = null),
                link(null),
                link(42),
                link("https://a.example/" + "x".repeat(1024)),
                link("https://user:secret@a.example/i.png"),
                // Into this device or the local network, from a site on the internet
                link("https://192.168.1.1/router.png"),
                link("http://localhost:8080/i.png"),
                link("https://10.0.0.2/i.png"),
                // To another site over plain http, or a port pages may not use
                link("http://cdn.example/i.png"),
                link("https://a.example:25/i.png"),
                // The same address twice is tried once
                link("https://a.example/ok.png")
            ),
            pageUrl = "https://a.example/page",
            isTopLevel = true
        )
        assertEquals(listOf("https://a.example/ok.png"), icons?.map { it.url })
    }

    @Test
    fun declaredSiteIcons_aPageOnTheLocalNetwork_mayUseItsOwnAddresses() {
        val router = GeckoBrowserEngine.declaredSiteIcons(
            siteIcons(link("http://192.168.1.1/icon.png"), link("http://192.168.1.1:8080/other.png")),
            pageUrl = "http://192.168.1.1/admin",
            isTopLevel = true
        )
        assertEquals(listOf("http://192.168.1.1/icon.png", "http://192.168.1.1:8080/other.png"), router?.map { it.url })
        // A plain-http site may use its own address, as for its /favicon.ico
        val plain = GeckoBrowserEngine.declaredSiteIcons(siteIcons(link("http://neverssl.com/i.png")), "http://neverssl.com/", true)
        assertEquals(listOf("http://neverssl.com/i.png"), plain?.map { it.url })
    }

    @Test
    fun declaredSiteIcons_readsAtMostSixteen_andKeepsAtMostEight() {
        val many = (1..40).map { link("https://a.example/$it.png") }.toTypedArray()
        val icons = GeckoBrowserEngine.declaredSiteIcons(siteIcons(*many), "https://a.example/", true)
        assertEquals((1..8).map { "https://a.example/$it.png" }, icons?.map { it.url })
        // Sixteen read: the seventeenth is never looked at, even when the first are refused
        val refusedFirst = (1..16).map { link("https://192.168.0.$it/i.png") } + link("https://a.example/late.png")
        assertEquals(emptyList<String>(), GeckoBrowserEngine.declaredSiteIcons(siteIcons(*refusedFirst.toTypedArray()), "https://a.example/", true)?.map { it.url })
    }

    private fun openLink(url: Any?, type: Any? = "openLink", foreground: Boolean? = null): JSONObject =
        JSONObject().apply {
            if (type != null) put("type", type)
            if (url != null) put("url", url)
            if (foreground != null) put("foreground", foreground)
        }

    @Test
    fun linkOpenRequest_acceptsHttpAndHttps_inAnyLetterCase() {
        for (url in listOf("http://example.com/a", "https://example.com/a?b=1#c", "HTTPS://EXAMPLE.COM/", "HtTp://example.com")) {
            val request = GeckoBrowserEngine.linkOpenRequest(openLink(url))
            assertEquals(url, request?.url)
            assertFalse(url, request!!.inForeground)
        }
    }

    @Test
    fun linkOpenRequest_readsTheForegroundFlag() {
        assertTrue(GeckoBrowserEngine.linkOpenRequest(openLink("https://a.example/", foreground = true))!!.inForeground)
        assertFalse(GeckoBrowserEngine.linkOpenRequest(openLink("https://a.example/", foreground = false))!!.inForeground)
        assertFalse(GeckoBrowserEngine.linkOpenRequest(openLink("https://a.example/"))!!.inForeground)
    }

    @Test
    fun linkOpenRequest_refusesAnythingButWebAddresses() {
        for (url in listOf(
            "javascript:alert(1)", "data:text/html,hi", "file:///etc/passwd", "about:config",
            "blob:https://example.com/1234", "", "ftp://example.com/", "example.com", " https://example.com/"
        )) {
            assertNull(url, GeckoBrowserEngine.linkOpenRequest(openLink(url)))
        }
        assertNull("missing url", GeckoBrowserEngine.linkOpenRequest(openLink(null)))
    }

    @Test
    fun linkOpenRequest_refusesTheWrongTypeAndNonObjectMessages() {
        assertNull(GeckoBrowserEngine.linkOpenRequest(openLink("https://a.example/", type = "pageMenu")))
        assertNull(GeckoBrowserEngine.linkOpenRequest(openLink("https://a.example/", type = null)))
        assertNull(GeckoBrowserEngine.linkOpenRequest("https://a.example/"))
        assertNull(GeckoBrowserEngine.linkOpenRequest(null))
        assertNull(GeckoBrowserEngine.linkOpenRequest(JSONArray().put("openLink")))
    }
}
