package com.amiliaresis.namesnatcher.exporters

import burp.api.montoya.http.message.HttpRequestResponse
import burp.api.montoya.http.message.StatusCodeClass
import burp.api.montoya.http.message.requests.HttpRequest
import burp.api.montoya.http.message.responses.HttpResponse
import burp.api.montoya.http.message.params.HttpParameter
import burp.api.montoya.http.message.params.HttpParameterType
import burp.api.montoya.http.message.params.ParsedHttpParameter
import burp.api.montoya.http.HttpService
import burp.api.montoya.ui.contextmenu.ContextMenuEvent
import burp.api.montoya.ui.contextmenu.ContextMenuItemsProvider
import burp.api.montoya.ui.editor.EditorOptions
import burp.api.montoya.scanner.audit.issues.AuditIssue
import burp.api.montoya.scanner.audit.issues.AuditIssueSeverity
import burp.api.montoya.scanner.audit.issues.AuditIssueConfidence
import burp.api.montoya.sitemap.SiteMapFilter
import burp.api.montoya.core.ByteArray
import java.util.Scanner;
import java.io.File
import java.security.MessageDigest
import java.nio.charset.StandardCharsets
import javax.imageio.ImageIO
import javax.swing.*
import java.awt.*
import java.awt.image.BufferedImage
import kotlin.text.HexFormat

import com.amiliaresis.namesnatcher.*

class ExportScreenshots() : ContextMenuItemsProvider {

    override fun provideMenuItems(event: ContextMenuEvent): List<JMenuItem> {
        val requestResponses = if (event.messageEditorRequestResponse().isPresent) listOf(event.messageEditorRequestResponse().get().requestResponse())
        else event.selectedRequestResponses()

        val exportScreenshots = JMenuItem("Export Screenshots")

        exportScreenshots.addActionListener {
            Thread {
                for (requestResponse in requestResponses.shuffled()) {                  
                    _api.logging().logToOutput("[${Thread.currentThread().name}] Exporting response screenshot ${requestResponse.request().url()}")
                    try {
                        screenshotResponse(requestResponse)
                    } catch (e: Exception) {
                        _api.logging().logToError(e.stackTraceToString())
                    }
                }
            }.start()
        }

        return listOf(exportScreenshots)
    }
    
    private fun screenshotResponse(requestResponse: HttpRequestResponse) {
        if (!requestResponse.hasResponse()) 
            return;

        val response = requestResponse.response()
        
        var filename = "${requestResponse.request().pathWithoutQuery()}.${sha1(response.bodyToString())}.png"

        var screenshotFile = File(_settings.getString(NameSnatcher.SETTING_DATA_DIRECTORY), filename)
        
        screenshotFile.getParentFile().mkdirs()

        captureToFile(response, screenshotFile)
    }

    private fun sha1(input: String): String {
        val bytes = input.toByteArray(StandardCharsets.UTF_8)
        val md = MessageDigest.getInstance("SHA-1")
        val digest = md.digest(bytes)
        return digest.fold("") { str, byte -> str + "%02x".format(byte) }
    }

    // --- Public surface -------------------------------------------------------

    /** Full workflow: render → capture → save. Blocks the calling thread. */
    fun captureToFile(response: HttpResponse, destination: File) {
        _api.logging().logToOutput("captureToFile → ${destination.absolutePath}")
        val latch = java.util.concurrent.CountDownLatch(1)
        SwingUtilities.invokeLater {
            renderAndCapture(response) { image ->
                _api.logging().logToOutput("runCatching")
                runCatching { save(image, destination) }
                    .onSuccess { _api.logging().logToOutput("Saved → ${destination.absolutePath}") }
                    .onFailure { _api.logging().logToError("Save failed: ${it.message}") }
                latch.countDown()
            }
        }
        latch.await()
    }

    /**
     * Low-level: renders the response, invokes [onCapture] on the EDT with the
     * resulting BufferedImage. The dialog is disposed before the callback fires.
     * Must be called on the EDT.
     */
    fun renderAndCapture(response: HttpResponse, onCapture: (BufferedImage) -> Unit) {
        _api.logging().logToOutput("renderAndCapture")

        require(SwingUtilities.isEventDispatchThread()) {
            "renderAndCapture must be called on the EDT"
        }

        val (dialog, editorComponent) = buildRenderDialog(response)
        dialog.isVisible = true

        // Step 1 — select the Render tab once the peer is realised
        Timer(TAB_SELECT_DELAY_MS) {
            if (!selectRenderTab(editorComponent)) {
                _api.logging().logToOutput("Render tab not found — capturing active tab.")
            }

            // Step 2 — wait for CEF to paint, then grab pixels
            Timer(_settings.getInteger(NameSnatcher.SETTING_SCREENSHOT_RENDER_DELAY_MS)) {
                val image = grab(editorComponent)
                dialog.dispose()
                if (image != null) onCapture(image)
                else _api.logging().logToError("Capture returned null — component not showing.")
            }.oneShot()
        }.oneShot()
    }

    // --- Internal helpers ----------------------------------------------------

    private fun buildRenderDialog(response: HttpResponse): Pair<JDialog, Component> {
        val editor = _api.userInterface()
            .createHttpResponseEditor(EditorOptions.READ_ONLY)
            .also { it.setResponse(response) }

        val editorComponent = editor.uiComponent()

        val statusLabel = JLabel("  Rendering… screenshot will be captured automatically.")
            .apply { border = BorderFactory.createEmptyBorder(4, 8, 4, 8) }

        val dialog = JDialog(null as Frame?, "Rendering response", false).apply {
            defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
            setSize(_settings.getInteger(NameSnatcher.SETTING_SCREENSHOT_WIDTH), _settings.getInteger(NameSnatcher.SETTING_SCREENSHOT_HEIGHT))
            layout = BorderLayout()
            add(editorComponent, BorderLayout.CENTER)
            add(statusLabel,     BorderLayout.SOUTH)
            setLocationRelativeTo(null)
        }

        return dialog to editorComponent
    }

    /** Walks the component tree and activates the first tab titled "Render". */
    private fun selectRenderTab(root: Component): Boolean {
        if (root is JTabbedPane) {
            for (i in 0 until root.tabCount) {
                if (root.getTitleAt(i).equals("Render", ignoreCase = true)) {
                    root.selectedIndex = i
                    return true
                }
            }
        }
        return root is Container && root.components.any { selectRenderTab(it) }
    }

    /**
     * Uses [Robot] to capture the on-screen pixels occupied by [component].
     *
     * Component.paint() is intentionally NOT used here — Burp's Render tab is
     * backed by a native CEF surface that bypasses Swing's lightweight paint
     * pipeline, so paint() only captures borders/scrollbars. Robot reads the OS
     * compositor output and captures native content too.
     */
    private fun grab(component: Component): BufferedImage? {
        if (!component.isShowing) return null
        return runCatching {
            val bounds = Rectangle(component.locationOnScreen, component.size)
            Robot().apply { waitForIdle() }.createScreenCapture(bounds)
        }.getOrNull()
    }

    private fun save(image: BufferedImage, destination: File) {
        destination.parentFile?.mkdirs()
        ImageIO.write(image, "png", destination)
    }

    private companion object {
        const val TAB_SELECT_DELAY_MS = 400
    }
}

// Extension to cut the isRepeats boilerplate on every timer
private fun Timer.oneShot(): Timer = apply { isRepeats = false; start() }