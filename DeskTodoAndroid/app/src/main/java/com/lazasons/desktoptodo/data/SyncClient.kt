package com.lazasons.desktoptodo.data

import android.content.Context
import com.lazasons.desktoptodo.domain.Link
import com.lazasons.desktoptodo.domain.SyncMap
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class SyncClient(private val context: Context) {
    private val dao = AppDb.get(context).dao()

    suspend fun syncOnce() {
        val config = SyncConfig.load(context) ?: return
        val deviceId = SyncConfig.deviceId(context)
        val baseline = SyncConfig.needsBaseline(context)
        if (baseline) {
            dao.clearTasksPending()
            dao.clearProjectsPending()
            dao.clearTagsPending()
            SyncConfig.setCursor(context, 0)
        }
        val sent = HashMap<String, Long>()
        val body = JSONObject()
            .put("deviceId", deviceId)
            .put("cursor", SyncConfig.cursor(context))
            .put("tasks", if (baseline) JSONArray() else pendingTasks(deviceId, sent))
            .put("tags", if (baseline) JSONArray() else pendingTags(deviceId, sent))
            .put("views", JSONArray())
        val response = post(config.first, config.second, body)
        apply(response, deviceId, sent, baseline)
        if (baseline) SyncConfig.markBaseline(context)
        SyncConfig.setCursor(context, response.optLong("cursor"))
        SyncConfig.rememberOk(context)
    }

    private suspend fun pendingTasks(deviceId: String, sent: MutableMap<String, Long>): JSONArray {
        val array = JSONArray()
        dao.pendingTasks().take(400).forEach { entity ->
            val updated = if (entity.updatedAt > 0) entity.updatedAt else entity.createdAt
            sent["task:${entity.id}"] = updated
            array.put(taskJson(entity, deviceId, updated))
        }
        return array
    }

    private suspend fun pendingTags(deviceId: String, sent: MutableMap<String, Long>): JSONArray {
        val array = JSONArray()
        val now = System.currentTimeMillis()
        data class Row(val id: String, val name: String, val color: String, val kind: String, val updatedAt: Long, val deletedAt: Long?, val device: String)
        val rows = dao.pendingProjects().map {
            Row(it.id, it.name, SyncMap.colorToHex(it.color), "project", if (it.updatedAt > 0) it.updatedAt else now, it.deletedAt, it.syncDevice)
        } + dao.pendingTags().map {
            Row(it.id, it.name, "#C7A98C", "tag", if (it.updatedAt > 0) it.updatedAt else now, it.deletedAt, it.syncDevice)
        }
        rows.take(400).forEach { row ->
            sent["tag:${row.id}"] = row.updatedAt
            array.put(
                JSONObject()
                    .put("id", row.id)
                    .put("name", row.name)
                    .put("color", row.color)
                    .put("kind", row.kind)
                    .put("updatedAt", row.updatedAt)
                    .put("deletedAt", row.deletedAt ?: JSONObject.NULL)
                    .put("deviceId", row.device.ifBlank { deviceId }),
            )
        }
        return array
    }

    private fun taskJson(entity: TaskEntity, deviceId: String, updated: Long): JSONObject {
        val links = JSONArray()
        readLinks(entity.linksJson).forEachIndexed { index, link ->
            links.put(
                JSONObject()
                    .put("id", link.id)
                    .put("kind", SyncMap.linkKindToCanonical(link.kind, link.url))
                    .put("target", link.url)
                    .put("display", link.title)
                    .put("sortOrder", index),
            )
        }
        val tagIds = JSONArray()
        entity.tagIds.split(',').filter { it.isNotBlank() }.forEach { tagIds.put(it) }
        return JSONObject()
            .put("id", entity.id)
            .put("title", entity.title)
            .put("note", entity.notes)
            .put("status", if (entity.done) 1 else 0)
            .put("priority", SyncMap.priorityToInt(entity.priority))
            .put("dueAt", entity.dueAt ?: JSONObject.NULL)
            .put("createdAt", entity.createdAt)
            .put("updatedAt", updated)
            .put("completedAt", entity.doneAt ?: JSONObject.NULL)
            .put("sortOrder", 0)
            .put("deletedAt", entity.deletedAt ?: JSONObject.NULL)
            .put("projectId", entity.projectId ?: JSONObject.NULL)
            .put("tagIds", tagIds)
            .put("links", links)
            .put("deviceId", entity.syncDevice.ifBlank { deviceId })
    }

    private suspend fun apply(response: JSONObject, deviceId: String, sent: Map<String, Long>, force: Boolean) {
        val tags = response.optJSONArray("tags") ?: JSONArray()
        for (i in 0 until tags.length()) {
            val doc = tags.getJSONObject(i)
            if (doc.optString("kind") == "project") applyProject(doc, deviceId, sent, force) else applyTag(doc, deviceId, sent, force)
        }
        val tasks = response.optJSONArray("tasks") ?: JSONArray()
        for (i in 0 until tasks.length()) applyTask(tasks.getJSONObject(i), deviceId, sent, force)
    }

    private suspend fun applyProject(doc: JSONObject, deviceId: String, sent: Map<String, Long>, force: Boolean) {
        val id = doc.getString("id")
        val local = dao.projectById(id)
        if (!take(local?.updatedAt, local?.pendingSync == 1, local?.syncDevice, doc, deviceId, sent["tag:$id"], force)) return
        dao.upsertProject(
            ProjectEntity(
                id = id,
                name = doc.optString("name"),
                color = SyncMap.hexToColor(doc.optString("color")),
                updatedAt = doc.getLong("updatedAt"),
                deletedAt = doc.optNullableLong("deletedAt"),
                pendingSync = 0,
                syncDevice = doc.optString("deviceId"),
            ),
        )
    }

    private suspend fun applyTag(doc: JSONObject, deviceId: String, sent: Map<String, Long>, force: Boolean) {
        val id = doc.getString("id")
        val local = dao.tagById(id)
        if (!take(local?.updatedAt, local?.pendingSync == 1, local?.syncDevice, doc, deviceId, sent["tag:$id"], force)) return
        dao.upsertTag(
            TagEntity(
                id = id,
                name = doc.optString("name"),
                updatedAt = doc.getLong("updatedAt"),
                deletedAt = doc.optNullableLong("deletedAt"),
                pendingSync = 0,
                syncDevice = doc.optString("deviceId"),
            ),
        )
    }

    private suspend fun applyTask(doc: JSONObject, deviceId: String, sent: Map<String, Long>, force: Boolean) {
        val id = doc.getString("id")
        val local = dao.taskById(id)
        if (!take(local?.updatedAt, local?.pendingSync == 1, local?.syncDevice, doc, deviceId, sent["task:$id"], force)) return
        val tagIds = doc.optJSONArray("tagIds") ?: JSONArray()
        val ids = buildList {
            for (i in 0 until tagIds.length()) add(tagIds.getString(i))
        }
        val links = doc.optJSONArray("links") ?: JSONArray()
        val linkJson = JSONArray()
        for (i in 0 until links.length()) {
            val link = links.getJSONObject(i)
            val kind = link.optString("kind")
            linkJson.put(
                JSONObject()
                    .put("id", link.optString("id"))
                    .put("kind", SyncMap.linkKindFromCanonical(kind))
                    .put("title", link.optString("display"))
                    .put("url", link.optString("target")),
            )
        }
        dao.upsertTask(
            TaskEntity(
                id = id,
                title = doc.optString("title").ifBlank { "已删除" },
                notes = doc.optString("note"),
                projectId = doc.optNullableString("projectId"),
                tagIds = ids.joinToString(","),
                priority = SyncMap.priorityFromInt(doc.optInt("priority")),
                dueAt = doc.optNullableLong("dueAt"),
                linksJson = linkJson.toString(),
                done = doc.optInt("status") == 1,
                doneAt = doc.optNullableLong("completedAt"),
                createdAt = doc.optLong("createdAt"),
                updatedAt = doc.getLong("updatedAt"),
                deletedAt = doc.optNullableLong("deletedAt"),
                pendingSync = 0,
                syncDevice = doc.optString("deviceId"),
            ),
        )
    }

    private fun take(
        localUpdated: Long?,
        pending: Boolean,
        localDevice: String?,
        doc: JSONObject,
        deviceId: String,
        sentAt: Long?,
        force: Boolean,
    ): Boolean {
        if (force || localUpdated == null) return true
        if (sentAt != null && localUpdated == sentAt) return true
        val existingDevice = if (pending) localDevice?.ifBlank { deviceId } else localDevice
        return SyncMap.incomingWins(doc.getLong("updatedAt"), doc.optString("deviceId"), localUpdated, existingDevice)
    }

    private fun post(serverUrl: String, token: String, body: JSONObject): JSONObject {
        val connection = (URL("$serverUrl/v1/sync").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("authorization", "Bearer $token")
            setRequestProperty("content-type", "application/json")
        }
        connection.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw IllegalStateException("同步失败（$code）")
        return JSONObject(text)
    }
}

private fun readLinks(json: String): List<Link> = runCatching {
    val array = JSONArray(json)
    buildList {
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            add(Link(item.getString("id"), item.optString("kind"), item.optString("title"), item.optString("url")))
        }
    }
}.getOrDefault(emptyList())

private fun JSONObject.optNullableLong(key: String): Long? =
    if (isNull(key)) null else optLong(key).takeIf { has(key) }

private fun JSONObject.optNullableString(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
