package com.amiliaresis.namesnatcher.exporters

import burp.api.montoya.http.message.HttpRequestResponse
import burp.api.montoya.http.message.responses.HttpResponse
import burp.api.montoya.ui.contextmenu.ContextMenuEvent
import burp.api.montoya.ui.contextmenu.ContextMenuItemsProvider
import burp.api.montoya.ui.editor.EditorOptions
import java.security.MessageDigest
import java.nio.charset.StandardCharsets
import javax.imageio.ImageIO
import javax.swing.*
import java.awt.*
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File
import java.util.concurrent.CountDownLatch

import com.amiliaresis.namesnatcher.*

class ExportScreenshots() : ContextMenuItemsProvider {

    companion object {
        private const val TAB_SELECT_DELAY   = 400
    }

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

        var screenshotFile = fileUnder(configuredDataDirectory(), filename)
        
        screenshotFile.getParentFile().mkdirs()

        captureResponse(response, screenshotFile)
    }

    private fun sha1(input: String): String {
        val bytes = input.toByteArray(StandardCharsets.UTF_8)
        val md = MessageDigest.getInstance("SHA-1")
        val digest = md.digest(bytes)
        return digest.fold("") { str, byte -> str + "%02x".format(byte) }
    }

    /** Renders [response], screenshots it to [outputFile], and returns once the dialog has closed. */
    fun captureResponse(response: HttpResponse, outputFile: File) {
        check(!SwingUtilities.isEventDispatchThread()) { "captureResponse blocks, so it must not run on the EDT" }

        // Robot grabs whatever is on screen, so render one response at a time: dialogs opened
        // together sit on top of each other and end up in each other's screenshots.
        val closed = CountDownLatch(1)

        SwingUtilities.invokeLater {
            try {

                // 1. Create Burp's built-in response editor (same engine as Repeater's Render tab)
                val editor = _api.userInterface().createHttpResponseEditor(EditorOptions.READ_ONLY)
                editor.setResponse(response)
                val editorComponent = editor.uiComponent()

                // 2. Place it in a visible dialog — CEF needs a real native window handle
                val dialog = JDialog(null as Frame?, "Rendering…", false).apply {
                    defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
                    addWindowListener(object : WindowAdapter() {
                        override fun windowClosed(e: WindowEvent) = closed.countDown()
                    })
                    setSize(_settings.getInteger(NameSnatcher.SETTING_SCREENSHOT_WIDTH),
                            _settings.getInteger(NameSnatcher.SETTING_SCREENSHOT_HEIGHT))
                    layout = BorderLayout()
                    add(editorComponent, BorderLayout.CENTER)
                    add(JLabel("  Rendering response… screenshot will be taken automatically.")
                        .also { it.border = BorderFactory.createEmptyBorder(4, 8, 4, 8) },
                        BorderLayout.SOUTH)
                    setLocationRelativeTo(null)
                    isVisible = true
                }

                // 3. After a short pause, switch to the Render tab, then start the render countdown
                Timer(TAB_SELECT_DELAY) {
                    selectRenderTab(editorComponent).also { found ->
                        if (!found) _api.logging().logToOutput("Render tab not found — capturing active tab.")
                    }

                    Timer(_settings.getInteger(NameSnatcher.SETTING_SCREENSHOT_RENDER_DELAY_MS)) {
                        runCatching {
                            check(editorComponent.isShowing) { "Component not visible" }

                            val origin = editorComponent.locationOnScreen
                            val bounds = Rectangle(origin, editorComponent.size)

                            val robot = Robot()
                            robot.waitForIdle()                           // flush pending paint events

                            val screenshot = robot.createScreenCapture(bounds)
                            outputFile.parentFile?.mkdirs()
                            ImageIO.write(screenshot, "png", outputFile)

                            _api.logging().logToOutput(
                                "Saved ${outputFile.absolutePath} " +
                                "(${screenshot.width}×${screenshot.height} px)")

                            // Show confirmation then auto-close
                            (dialog.contentPane.layout as BorderLayout)
                                .getLayoutComponent(BorderLayout.SOUTH)
                                .let { (it as? JLabel)?.text = "  ✓ Saved: ${outputFile.absolutePath}" }
                            dialog.repaint()
                            Timer(1500) { dialog.dispose() }.also { it.isRepeats = false; it.start() }

                        }.onFailure { ex ->
                            _api.logging().logToError("Capture failed: ${ex.message}")
                            dialog.dispose()
                            SwingUtilities.invokeLater {
                                JOptionPane.showMessageDialog(null, ex.message,
                                    "Screenshot Failed", JOptionPane.ERROR_MESSAGE)
                            }
                        }
                    }.also { it.isRepeats = false; it.start() }

                }.also { it.isRepeats = false; it.start() }
            } catch (e: Exception) {
                _api.logging().logToError("Capture failed: ${e.message}")
                closed.countDown()
            }
        }

        closed.await()
    }

    /** Walks the component tree and activates the tab titled "Render". */
    private fun selectRenderTab(root: Component): Boolean {
        if (root is JTabbedPane) {
            repeat(root.tabCount) { i ->
                if (root.getTitleAt(i).equals("Render", ignoreCase = true)) {
                    root.selectedIndex = i
                    return true
                }
            }
        }
        return root is Container && root.components.any { selectRenderTab(it) }
    }
}
