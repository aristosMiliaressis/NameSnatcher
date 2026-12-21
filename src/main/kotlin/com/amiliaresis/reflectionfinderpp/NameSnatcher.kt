package com.amiliaresis.namesnatcher

import burp.api.montoya.BurpExtension
import burp.api.montoya.MontoyaApi
import burp.api.montoya.extension.ExtensionUnloadingHandler;
import burp.api.montoya.ui.menu.BasicMenuItem;
import burp.api.montoya.ui.menu.Menu;
import burp.api.montoya.ui.menu.MenuItem;
import burp.api.montoya.ui.settings.SettingsPanel
import burp.api.montoya.ui.settings.SettingsPanelBuilder
import burp.api.montoya.ui.settings.SettingsPanelPersistence
import burp.api.montoya.ui.settings.SettingsPanelSetting
import burp.api.montoya.ui.settings.SettingsPanelWithData
import javax.swing.SwingUtilities
import java.io.File

import com.amiliaresis.namesnatcher.exporters.*

internal lateinit var _api: MontoyaApi
internal lateinit var _settings: SettingsPanelWithData
internal var _isUnloaded = false

/** The configured data directory, with a leading `~` expanded to the user's home directory. */
internal fun configuredDataDirectory(): File {
    val dir = _settings.getString(NameSnatcher.SETTING_DATA_DIRECTORY)
    val home = System.getProperty("user.home")
    return when {
        dir == "~" -> File(home)
        dir.startsWith("~/") || dir.startsWith("~\\") -> File(home, dir.substring(2))
        else -> File(dir)
    }
}

/**
 * Maps a request path (plus any suffix) to a file under [base]. `.` and `..` segments are escaped,
 * so exporting a request such as `GET /../../etc/passwd` can't write outside the data directory.
 */
internal fun fileUnder(base: File, requestPath: String): File {
    val relative = requestPath.split('/', '\\')
        .joinToString("/") { if (it == "." || it == "..") it.replace(".", "%2e") else it }
    val file = File(base, relative)
    require(file.canonicalFile.toPath().startsWith(base.canonicalFile.toPath())) {
        "Refusing to write outside $base: $requestPath"
    }
    return file
}

class NameSnatcher : BurpExtension, ExtensionUnloadingHandler {

    companion object {
        const val name = "NameSnatcher"
        const val version = "v1.0.0"

        const val SETTING_DATA_DIRECTORY = "Data Directory"
        const val SETTING_EXPORT_REQUEST = "Export Responses > Include request"
        const val SETTING_EXPORT_RESPONSE_HEADERS = "Export Responses > Include response headers"
        const val SETTING_SCREENSHOT_HEIGHT = "Export Screenshots > Image height"
        const val SETTING_SCREENSHOT_WIDTH = "Export Screenshots > Image width"
        const val SETTING_SCREENSHOT_RENDER_DELAY_MS = "Export Screenshots > Render delay (ms)"
    }

    override fun initialize(api: MontoyaApi) {
        _api = api
        api.extension().setName(name)
        api.extension().registerUnloadingHandler(this)

        _settings = SettingsPanelBuilder.settingsPanel()
            .withPersistence(SettingsPanelPersistence.USER_SETTINGS)
            .withTitle("${name} Settings")
            .withKeywords(name, "settings")
            .withSettings(
                SettingsPanelSetting.stringSetting(SETTING_DATA_DIRECTORY, "~/.NameSnatcher/"),
                SettingsPanelSetting.booleanSetting(SETTING_EXPORT_REQUEST, false),
                SettingsPanelSetting.booleanSetting(SETTING_EXPORT_RESPONSE_HEADERS, false),
                SettingsPanelSetting.integerSetting(SETTING_SCREENSHOT_HEIGHT, 900),
                SettingsPanelSetting.integerSetting(SETTING_SCREENSHOT_WIDTH, 1280),
                SettingsPanelSetting.integerSetting(SETTING_SCREENSHOT_RENDER_DELAY_MS, 2500)
                )
            .build()
        
        _api.userInterface().registerSettingsPanel(_settings);

        api.scanner().registerScanCheck(ExportRequestResponseFields())
        
        api.userInterface().registerContextMenuItemsProvider(ExportResponses())
        api.userInterface().registerContextMenuItemsProvider(ExportScreenshots())

        api.logging().logToOutput("$name $version loaded.")
    }

    override fun extensionUnloaded() {
        _api.logging().logToOutput("Unloaded $name $version");
        _isUnloaded = true
    }
}
