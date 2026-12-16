package com.orbitdesk.app.data

import android.content.Context
import androidx.core.content.edit
import com.orbitdesk.app.domain.Computer
import com.orbitdesk.app.domain.DisplayPlan
import com.orbitdesk.app.domain.Workspace
import org.json.JSONArray
import org.json.JSONObject

class Computers(context: Context) {
    private val storage = context.getSharedPreferences("orbit.connections", Context.MODE_PRIVATE)

    fun read(): List<Computer> = runCatching {
        val records = JSONArray(storage.getString("profiles", "[]"))
        List(records.length()) { index ->
            val item = records.getJSONObject(index)
            val legacy = if (item.optBoolean("hd")) DisplayPlan.HD else DisplayPlan()
            val plan = DisplayPlan(item.optInt("width", legacy.width), item.optInt("height", legacy.height),
                item.optInt("screens", 1))
            Computer(item.getString("host"), item.getString("port"), item.getString("user"),
                if (plan.valid) plan else legacy,
                item.optInt("desktopScale", 0).takeIf { it in Computer.scales } ?: 0)
        }.filter { it.problem() == null }
    }.getOrDefault(emptyList())

    fun write(profiles: List<Computer>) {
        val records = JSONArray()
        profiles.forEach { profile ->
            records.put(JSONObject().put("host", profile.host).put("port", profile.port)
                .put("user", profile.user).put("width", profile.width).put("height", profile.height)
                .put("screens", profile.display.screens).put("desktopScale", profile.desktopScale))
        }
        storage.edit { putString("profiles", records.toString()) }
    }

    private fun key(computer: Computer) = "cert:" + computer.address.lowercase()

    private fun layoutKey(computer: Computer?) = if (computer == null) "demo-layout" else "layout:" + computer.id

    fun layout(computer: Computer?) = Workspace.decode(storage.getString(layoutKey(computer), null))

    fun rememberLayout(computer: Computer?, layout: Workspace) {
        storage.edit { putString(layoutKey(computer), layout.encode()) }
    }

    fun forgetLayout(computer: Computer) {
        storage.edit { remove(layoutKey(computer)) }
    }

    fun pin(computer: Computer): String? = storage.getString(key(computer), null)

    fun rememberPin(computer: Computer, fingerprint: String) {
        storage.edit { putString(key(computer), fingerprint) }
    }

    fun forgetPin(computer: Computer) {
        storage.edit { remove(key(computer)) }
    }
}
