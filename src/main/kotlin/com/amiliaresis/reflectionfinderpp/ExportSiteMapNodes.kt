package com.amiliaresis.namesnatcher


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
import kotlin.text.HexFormat

import com.amiliaresis.namesnatcher.*

class ExportSiteMapNodes() : ContextMenuItemsProvider {
    internal val THREADS = 12
    internal val BASE_PATH = "/tmp/NameSnatcher"

    override fun provideMenuItems(event: ContextMenuEvent): List<JMenuItem> {
        val requestResponses = if (event.messageEditorRequestResponse().isPresent) listOf(event.messageEditorRequestResponse().get().requestResponse())
        else event.selectedRequestResponses()

        val cacheRuleEnum = JMenuItem("Export SiteMap Nodes")

        cacheRuleEnum.addActionListener {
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

        return listOf(cacheRuleEnum)
    }

    private fun export(requestResponse: HttpRequestResponse) {
        
        val path = requestResponse.request().pathWithoutQuery()
        
        var responseFile = File(_settings.dataDirectory, path)
        responseFile.getParentFile().mkdirs()

        if (_settings.exportRequests) {
            var requestFile = File(_settings.dataDirectory, "${path}.request.http")

            if (!requestFile.exists())
                requestFile.createNewFile()

            requestFile.writeText(requestResponse.request().toString())
        }

        if (requestResponse.hasResponse()) {
            if (!responseFile.exists()) 
                responseFile.createNewFile()
            
            responseFile.writeText(requestResponse.response().bodyToString())

            if (_settings.exportResponseHeaders) {
                var responseHeadersFile = File(_settings.dataDirectory, "${path}.responseHeaders.http")

                if (!responseHeadersFile.exists()) 
                    responseHeadersFile.createNewFile()
                
                responseHeadersFile.writeText(requestResponse.response().headers().toString())
            }
        }
    }
}