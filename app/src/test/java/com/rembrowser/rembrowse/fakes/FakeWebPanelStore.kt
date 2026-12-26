package com.rembrowser.rembrowse.fakes

import com.rembrowser.rembrowse.data.WebPanelStore
import com.rembrowser.rembrowse.model.WebPanel

class FakeWebPanelStore(vararg panels: WebPanel) : WebPanelStore {
    var saved: List<WebPanel> = panels.toList()
    var saveCount = 0

    override fun load(): List<WebPanel> = saved

    override fun save(panels: List<WebPanel>) {
        saveCount++
        saved = panels
    }
}
