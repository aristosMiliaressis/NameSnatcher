package com.amiliaresis.namesnatcher.exporters

import burp.api.montoya.http.message.HttpRequestResponse
import burp.api.montoya.http.message.StatusCodeClass
import burp.api.montoya.http.message.requests.HttpRequest
import burp.api.montoya.http.message.params.HttpParameter
import burp.api.montoya.http.message.params.HttpParameterType
import burp.api.montoya.http.message.params.ParsedHttpParameter
import burp.api.montoya.http.HttpService
import burp.api.montoya.ui.contextmenu.ContextMenuEvent
import burp.api.montoya.ui.contextmenu.ContextMenuItemsProvider
import burp.api.montoya.scanner.audit.issues.AuditIssue
import burp.api.montoya.scanner.audit.issues.AuditIssueSeverity
import burp.api.montoya.scanner.audit.issues.AuditIssueConfidence
import burp.api.montoya.sitemap.SiteMapFilter
import burp.api.montoya.core.ByteArray
import javax.swing.JMenuItem
import java.util.Scanner;
import java.io.File
import java.security.MessageDigest
import java.nio.charset.StandardCharsets
import kotlin.text.HexFormat

import com.amiliaresis.namesnatcher.*

class ExportResponses() : ContextMenuItemsProvider {
    internal val THREADS = 12

    override fun provideMenuItems(event: ContextMenuEvent): List<JMenuItem> {
        val requestResponses = if (event.messageEditorRequestResponse().isPresent) listOf(event.messageEditorRequestResponse().get().requestResponse())
        else event.selectedRequestResponses()

        val exportResponses = JMenuItem("Export Responses")

        exportResponses.addActionListener {
            for (chunk in requestResponses.shuffled().chunked(requestResponses.size / THREADS + 1)) {
                Thread {
                    var i = 0
                    for (requestResponse in chunk) {
                        i++
                        
                        _api.logging().logToOutput("[${Thread.currentThread().name} $i/${chunk.size}] Exporting request ${requestResponse.request().url()}")
                        try {
                            export(requestResponse)
                        } catch (e: Exception) {
                            _api.logging().logToError(e.stackTraceToString())
                        }
                    }
                }.start()
            }
        }

        return listOf(exportResponses)
    }

    private fun export(requestResponse: HttpRequestResponse) {
        
        val path = requestResponse.request().pathWithoutQuery()
        if (!requestResponse.hasResponse()) return;
        
        var outputFile = if (path.split("/").last().contains(".")) "${path.reversed().split(".").drop(1).joinToString(".").reversed()}.${sha1(requestResponse.response().bodyToString())}.${path.split(".").last()}"
                        else "${path}.${sha1(requestResponse.response().bodyToString())}"

        val dataDir = configuredDataDirectory()

        var responseFile = fileUnder(dataDir, outputFile)
        responseFile.getParentFile().mkdirs()

        if (_settings.getBoolean(NameSnatcher.SETTING_EXPORT_REQUEST)) {
            var requestFile = fileUnder(dataDir, "${path}.request.http")

            if (!requestFile.exists())
                requestFile.createNewFile()

            requestFile.writeBytes(requestResponse.request().toByteArray().getBytes())
        }

        if (requestResponse.hasResponse()) {
            if (!responseFile.exists()) 
                responseFile.createNewFile()
            
            responseFile.writeBytes(requestResponse.response().body().getBytes())

            if (_settings.getBoolean(NameSnatcher.SETTING_EXPORT_RESPONSE_HEADERS)) {
                var responseHeadersFile = fileUnder(dataDir, "${path}.responseHeaders.http")

                if (!responseHeadersFile.exists()) 
                    responseHeadersFile.createNewFile()
                
                responseHeadersFile.writeText(requestResponse.response().headers()
                    .joinToString("\r\n", postfix = "\r\n") { "${it.name()}: ${it.value()}" })
            }
        }
    }

    private fun sha1(input: String): String {
        val bytes = input.toByteArray(StandardCharsets.UTF_8)
        val md = MessageDigest.getInstance("SHA-1")
        val digest = md.digest(bytes)
        return digest.fold("") { str, byte -> str + "%02x".format(byte) }
    }
}