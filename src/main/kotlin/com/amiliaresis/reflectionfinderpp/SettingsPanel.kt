package com.amiliaresis.namesnatcher

import java.awt.Component
import java.awt.GridBagLayout
import javax.swing.*
import java.awt.event.ActionEvent
import java.awt.event.ActionListener
import java.awt.GridBagConstraints
import javax.swing.event.MenuEvent
import javax.swing.event.MenuListener
import javax.swing.text.NumberFormatter
import javax.swing.table.TableModel
import javax.swing.table.DefaultTableModel;

import com.amiliaresis.namesnatcher.*
import burp.api.montoya.MontoyaApi
import burp.api.montoya.persistence.PersistedList
import kotlinx.serialization.*
import kotlinx.serialization.json.Json

@Serializable
data class Settings(var dataDirectory: String, var exportRequests: Boolean, var exportResponseHeaders: Boolean)

internal var _settings = Json.decodeFromString(Settings.serializer(), 
                            (_api.persistence().extensionData().getString("SETTINGS") ?: Json.encodeToString(Settings.serializer(), Settings("/tmp", false, false)))
                        ); 

class SettingsPanel : JFrame() {

    init {
        this.setTitle("NameSnatcher Settings")
        this.setLayout(GridBagLayout())
        this.setSize(500, 250)
        this.setResizable(false)

        val panel = JPanel()
        panel.setLayout(GridBagLayout())
        val gbc = GridBagConstraints()

        val dceLabel = JLabel("Data Directory: ", SwingConstants.CENTER);
        val dceInput = JTextField(_settings.dataDirectory);
        gbc.gridy = 0
        gbc.gridx = 0
        panel.add(dceLabel, gbc)
        gbc.gridx = 1
        panel.add(dceInput, gbc)

        val exportRequestLabel = JLabel("Export request: ", SwingConstants.CENTER); 
        gbc.gridy = 1
        gbc.gridx = 0
        panel.add(exportRequestLabel, gbc)
        val exportRequestCheckbox = JCheckBox("", _settings.exportRequests); 
        gbc.gridx = 1
        panel.add(exportRequestCheckbox, gbc)

        val exportResponseHeadersLabel = JLabel("Export response headers: ", SwingConstants.CENTER); 
        gbc.gridy = 2
        gbc.gridx = 0
        panel.add(exportResponseHeadersLabel, gbc)
        val exportResponseHeadersCheckbox = JCheckBox("", _settings.exportResponseHeaders); 
        gbc.gridx = 1
        panel.add(exportResponseHeadersCheckbox, gbc)

        gbc.gridy = 3
        gbc.gridx = 1
        val saveBtn = JButton("Save");
        saveBtn.addActionListener {
            try {
                _settings.dataDirectory = dceInput.getText();
                _settings.exportRequests = exportRequestCheckbox.isSelected;
                _settings.exportResponseHeaders = exportResponseHeadersCheckbox.isSelected;
                _api.persistence().extensionData().setString("SETTINGS", Json.encodeToString(Settings.serializer(), _settings));

                PrintSettings()
            } catch (ex: Exception) {
                JOptionPane.showMessageDialog(this, "Exception. ${ex.message}");
            }

            JOptionPane.showMessageDialog(this, "Settings saved.");
        }

        panel.add(saveBtn, gbc)
        this.add(panel)
        this.setVisible(true)
    }
}

internal fun PrintSettings() {
    _api.logging().logToOutput("\n: Settings");
    _api.logging().logToOutput("> Data Directory: ${_settings.dataDirectory}");
    _api.logging().logToOutput("> Export Request: ${_settings.exportRequests}");
    _api.logging().logToOutput("> Export Response Headers: ${_settings.exportResponseHeaders}");
}