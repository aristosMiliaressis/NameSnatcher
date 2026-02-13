package com.amiliaresis.namesnatcher

import burp.api.montoya.BurpExtension
import burp.api.montoya.MontoyaApi
import burp.api.montoya.extension.ExtensionUnloadingHandler;
import burp.api.montoya.ui.menu.BasicMenuItem;
import burp.api.montoya.ui.menu.Menu;
import burp.api.montoya.ui.menu.MenuItem;
import javax.swing.SwingUtilities

import com.amiliaresis.namesnatcher.*

internal lateinit var _api: MontoyaApi
internal var _isUnloaded = false

class NameSnatcher : BurpExtension, ExtensionUnloadingHandler {

    companion object {
        const val name = "NameSnatcher"
        const val version = "v1.0.0"
    }

    override fun initialize(api: MontoyaApi) {
        _api = api
        api.extension().setName(name)
        api.logging().logToOutput("Loading $name $version")

        val settingsItem = BasicMenuItem.basicMenuItem("Settings")
            .withAction {
                SwingUtilities.invokeLater(
                    Runnable() {
                        SettingsPanel()
                    }
                )
            }
        api.userInterface().menuBar().registerMenu(Menu.menu(name).withMenuItems(settingsItem))
        PrintSettings()

        api.scanner().registerScanCheck(ExportRequestResponseFields())
        
        api.userInterface().registerContextMenuItemsProvider(ExportResponses())
    }

    override fun extensionUnloaded() {
        _api.logging().logToOutput("Unloaded $name $version");
        _isUnloaded = true
    }
}
