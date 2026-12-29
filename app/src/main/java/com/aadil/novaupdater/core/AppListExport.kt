package com.aadil.novaupdater.core

import org.json.JSONArray
import org.json.JSONObject

/** Turns the visible app list into JSON. Read-only: nothing on the phone changes. */
object AppListExport {
    fun toJson(apps: List<InstalledApp>): String {
        val array = JSONArray()
        for (app in apps) {
            array.put(
                JSONObject()
                    .put("packageName", app.packageName)
                    .put("label", app.label)
                    .put("versionName", app.versionName)
                    .put("versionCode", app.versionCode)
                    .put("isSystem", app.isSystem)
                    .put("isUpdatedSystem", app.isUpdatedSystem)
            )
        }
        return JSONObject().put("count", apps.size).put("apps", array).toString(2)
    }
}
