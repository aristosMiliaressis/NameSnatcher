package com.amiliaresis.namesnatcher.exporters

import burp.api.montoya.MontoyaApi
import burp.api.montoya.core.ByteArray
import burp.api.montoya.core.Marker
import burp.api.montoya.http.message.HttpRequestResponse
import burp.api.montoya.http.message.responses.HttpResponse
import burp.api.montoya.http.message.requests.HttpRequest
import burp.api.montoya.http.message.params.HttpParameterType
import burp.api.montoya.http.message.MimeType
import burp.api.montoya.scanner.AuditResult
import burp.api.montoya.scanner.AuditResult.auditResult
import burp.api.montoya.scanner.ConsolidationAction
import burp.api.montoya.scanner.ScanCheck
import burp.api.montoya.scanner.audit.insertionpoint.AuditInsertionPoint
import burp.api.montoya.scanner.audit.insertionpoint.AuditInsertionPointType
import burp.api.montoya.scanner.audit.issues.AuditIssue
import burp.api.montoya.scanner.audit.issues.AuditIssueSeverity
import burp.api.montoya.scanner.audit.issues.AuditIssueConfidence
import kotlin.random.Random
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.io.File
import java.util.concurrent.ConcurrentHashMap

import com.amiliaresis.namesnatcher.*

class ExportRequestResponseFields(): ScanCheck {

    internal val _paramLists = ConcurrentHashMap<String, File>()
    internal val _interestingParams = NameSnatcher::class.java.getResource("/interesting-params.txt").readText().split("\n")

    override fun activeAudit(baseRequestResponse: HttpRequestResponse, insertionPoint: AuditInsertionPoint): AuditResult {
        return auditResult(emptyList())
    }

    override fun passiveAudit(baseRequestResponse: HttpRequestResponse): AuditResult {

        val request = baseRequestResponse.request()
        val interestingObservedParams = mutableListOf<String>()

        var dataDirectory =  File(_settings.getString(NameSnatcher.SETTING_DATA_DIRECTORY), _api.project().name() + "/" + request.httpService().host())
        dataDirectory.mkdirs()

        if (_paramLists["$dataDirectory/path-segments.txt"] == null)
            _paramLists["$dataDirectory/path-segments.txt"] = File("$dataDirectory/path-segments.txt")
        
        val path = request.pathWithoutQuery()
        path.split("/").filter { it.isNotEmpty() }.forEach { addIfNotExists("$dataDirectory/path-segments.txt", it) }

        if (_paramLists["$dataDirectory/request-header-names.txt"] == null)
            _paramLists["$dataDirectory/request-header-names.txt"] = File("$dataDirectory/request-header-names.txt")
        
        request.headers().map { it.name() }.forEach { addIfNotExists("$dataDirectory/request-header-names.txt", it) }

        for (param in request.parameters()) {
            if (_interestingParams.contains(param.name().lowercase()) && !interestingObservedParams.contains(param.name().lowercase()))
                interestingObservedParams.add(param.name().lowercase())

            when (param.type()) {
                HttpParameterType.URL -> {
                    if (_paramLists["$dataDirectory/query-names.txt"] == null)
                        _paramLists["$dataDirectory/query-names.txt"] = File("$dataDirectory/query-names.txt")
                    
                    addIfNotExists("$dataDirectory/query-names.txt", param.name())
                }
                HttpParameterType.BODY -> {
                    if (_paramLists["$dataDirectory/urlencoded-names.txt"] == null)
                        _paramLists["$dataDirectory/urlencoded-names.txt"] = File("$dataDirectory/urlencoded-names.txt")
                    
                    addIfNotExists("$dataDirectory/urlencoded-names.txt", param.name())
                }
                HttpParameterType.JSON -> {
                    if (_paramLists["$dataDirectory/json-request-fields.txt"] == null)
                        _paramLists["$dataDirectory/json-request-fields.txt"] = File("$dataDirectory/json-request-fields.txt")
                    
                    addIfNotExists("$dataDirectory/json-request-fields.txt", param.name())
                }
                HttpParameterType.XML -> {
                    if (_paramLists["$dataDirectory/xml-request-fields.txt"] == null)
                        _paramLists["$dataDirectory/xml-request-fields.txt"] = File("$dataDirectory/xml-request-fields.txt")
                    
                    addIfNotExists("$dataDirectory/xml-request-fields.txt", param.name())
                }
                HttpParameterType.COOKIE -> {
                    if (_paramLists["$dataDirectory/cookie-names.txt"] == null)
                        _paramLists["$dataDirectory/cookie-names.txt"] = File("$dataDirectory/cookie-names.txt")
                    
                    addIfNotExists("$dataDirectory/cookie-names.txt", param.name())
                }
                HttpParameterType.MULTIPART_ATTRIBUTE -> {
                    if (_paramLists["$dataDirectory/multipart-names.txt"] == null)
                        _paramLists["$dataDirectory/multipart-names.txt"] = File("$dataDirectory/multipart-names.txt")
                    
                    addIfNotExists("$dataDirectory/multipart-names.txt", param.name())
                }
                else -> {}
            }
        }

        if (baseRequestResponse.hasResponse()) {
            if (_paramLists["$dataDirectory/response-header-names.txt"] == null)
                _paramLists["$dataDirectory/response-header-names.txt"] = File("$dataDirectory/response-header-names.txt")
            
            baseRequestResponse.response().headers().map { it.name() }.forEach { addIfNotExists("$dataDirectory/response-header-names.txt", it) }

            val responseBody = baseRequestResponse.response().bodyToString()
           
            if (baseRequestResponse.response().mimeType() == MimeType.JSON) {
                val jsonMatches = Regex("\"([^\"]+)\":").findAll(responseBody)
                if (_paramLists["$dataDirectory/response-json-fields.txt"] == null && jsonMatches.any())
                    _paramLists["$dataDirectory/response-json-fields.txt"] = File("$dataDirectory/response-json-fields.txt")
                jsonMatches.forEach { addIfNotExists("$dataDirectory/response-json-fields.txt", it.groups[1]?.value!!)}
            }

            
            if (baseRequestResponse.response().mimeType() == MimeType.XML) {
                // Element names only: skips closing tags, <?xml ?>, <!-- -->, <!DOCTYPE> and the "/" of <foo/>
                val xmlMatches = Regex("<([A-Za-z_][\\w.:-]*)[\\s/>]").findAll(responseBody)
                if (_paramLists["$dataDirectory/response-xml-fields.txt"] == null && xmlMatches.any())
                    _paramLists["$dataDirectory/response-xml-fields.txt"] = File("$dataDirectory/response-xml-fields.txt")
                xmlMatches.forEach { addIfNotExists("$dataDirectory/response-xml-fields.txt", it.groups[1]?.value!!)}
            }
        }
        
        if (interestingObservedParams.none())
            return auditResult(emptyList())
        
        return auditResult(AuditIssue.auditIssue("Found interesting parameters: ${interestingObservedParams.joinToString()}", 
            interestingObservedParams.joinToString(), null, request.url(), 
            AuditIssueSeverity.INFORMATION, AuditIssueConfidence.FIRM,
            null, null,	AuditIssueSeverity.INFORMATION, baseRequestResponse))
    }

    override fun consolidateIssues(newIssue: AuditIssue, existingIssue: AuditIssue): ConsolidationAction {
        return if(existingIssue.baseUrl() == newIssue.baseUrl() && existingIssue.name() == newIssue.name()) ConsolidationAction.KEEP_EXISTING
        else ConsolidationAction.KEEP_BOTH
    }

    // Burp runs passive checks on several threads; serialise the read-check-append so
    // two threads can't both see a name as missing and write it twice.
    @Synchronized
    private fun addIfNotExists(list: String, name: String) {
        if (!_paramLists[list]!!.exists())
            _paramLists[list]!!.createNewFile()
        
        if (_paramLists[list]!!.readLines().contains(name))
            return

        _paramLists[list]!!.appendText(name + "\n")
    }
}