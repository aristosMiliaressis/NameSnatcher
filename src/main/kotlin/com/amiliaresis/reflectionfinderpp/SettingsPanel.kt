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

class SettingsPanel : JFrame() {
    init {
        this.setTitle("NameSnatcher Settings")
        this.setLayout(GridBagLayout())
        this.setSize(400, 250)
        this.setResizable(false)

        val panel = JPanel()
        panel.setLayout(GridBagLayout())
        val gbc = GridBagConstraints()

        val dceLabel = JLabel("Data Directory: ", SwingConstants.CENTER);
        val dceInput = JTextField(_api.persistence().extensionData().getString("DATA_DIRECTORY")?.toString());
        gbc.gridy = 0
        gbc.gridx = 0
        panel.add(dceLabel, gbc)
        gbc.gridx = 1
        panel.add(dceInput, gbc)

        gbc.gridy = 1
        gbc.gridx = 1
        val saveBtn = JButton("Save");
        saveBtn.addActionListener {
            try {
                _api.persistence().extensionData().setString("DATA_DIRECTORY", dceInput.getText());
                
                SetDefaultSettings()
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

internal fun SetDefaultSettings() {
    if (_api.persistence().extensionData().getString("DATA_DIRECTORY") == null)
        _api.persistence().extensionData().setString("DATA_DIRECTORY", "/tmp");
   
    _api.logging().logToOutput("> Data Directory: ${_api.persistence().extensionData().getString("DATA_DIRECTORY")}");
}