import Foundation
import Security
import SwiftData

enum SyncConfig {
    private static let deviceKey = "syncDeviceId"
    private static let cursorKey = "syncCursor"
    private static let bootstrapKey = "syncBootstrapped"
    private static let lastOkKey = "syncLastOk"
    private static let lastErrorKey = "syncLastError"

    static func deviceId() -> String {
        if let existing = UserDefaults.standard.string(forKey: deviceKey), !existing.isEmpty {
            return existing
        }
        let created = UUID().uuidString
        UserDefaults.standard.set(created, forKey: deviceKey)
        return created
    }

    static func cursor() -> Int64 { Int64(UserDefaults.standard.integer(forKey: cursorKey)) }

    static func setCursor(_ value: Int64) {
        UserDefaults.standard.set(Int(value), forKey: cursorKey)
    }

    static func needsBootstrap() -> Bool { !UserDefaults.standard.bool(forKey: bootstrapKey) }

    static func markBootstrapped() { UserDefaults.standard.set(true, forKey: bootstrapKey) }

    static func rememberOk() {
        UserDefaults.standard.set(Date.now.timeIntervalSince1970, forKey: lastOkKey)
        UserDefaults.standard.removeObject(forKey: lastErrorKey)
    }

    static func rememberError(_ message: String) {
        UserDefaults.standard.set(String(message.prefix(500)), forKey: lastErrorKey)
    }

    static func lastOk() -> Date? {
        let value = UserDefaults.standard.double(forKey: lastOkKey)
        return value > 0 ? Date(timeIntervalSince1970: value) : nil
    }

    static func lastError() -> String? {
        UserDefaults.standard.string(forKey: lastErrorKey)
    }

    /// 没有 sync.json 就不同步。口令优先放钥匙串。
    static func load() -> (url: String, token: String)? {
        guard let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else {
            return nil
        }
        let file = base.appendingPathComponent("sync.json")
        guard let data = try? Data(contentsOf: file),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let rawUrl = json["serverUrl"] as? String else { return nil }
        let serverUrl = rawUrl.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        guard allowed(serverUrl) else { return nil }
        let fromFile = (json["token"] as? String) ?? ""
        let token = KeychainToken.load() ?? fromFile
        guard !token.isEmpty else { return nil }
        if !fromFile.isEmpty, KeychainToken.load() == nil { KeychainToken.save(fromFile) }
        return (serverUrl, token)
    }

    private static func allowed(_ url: String) -> Bool {
        let lower = url.lowercased()
        if lower.hasPrefix("https://") { return true }
        if lower.hasPrefix("http://127.0.0.1") || lower.hasPrefix("http://localhost") { return true }
        return false
    }
}

private enum KeychainToken {
    private static let service = "desktop-todo.sync"

    static func save(_ token: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: "token",
        ]
        SecItemDelete(query as CFDictionary)
        var add = query
        add[kSecValueData as String] = Data(token.utf8)
        SecItemAdd(add as CFDictionary, nil)
    }

    static func load() -> String? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: "token",
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }
}

enum SyncTouch {
    static func mark(_ task: TodoTask) {
        task.updatedAt = .now
        task.pendingSync = true
        task.syncDevice = SyncConfig.deviceId()
    }

    static func mark(_ project: Project) {
        project.updatedAt = .now
        project.pendingSync = true
        project.syncDevice = SyncConfig.deviceId()
    }

    static func mark(_ tag: Tag) {
        tag.updatedAt = .now
        tag.pendingSync = true
        tag.syncDevice = SyncConfig.deviceId()
    }
}

@MainActor
enum SyncCenter {
    private static var running = false
    private static var pokeTask: Task<Void, Never>?

    static func poke(_ context: ModelContext) {
        guard SyncConfig.load() != nil else { return }
        pokeTask?.cancel()
        pokeTask = Task {
            try? await Task.sleep(nanoseconds: 2_000_000_000)
            if Task.isCancelled { return }
            await syncNow(context)
        }
    }

    static func syncNow(_ context: ModelContext) async {
        guard !running, let config = SyncConfig.load() else { return }
        running = true
        defer { running = false }
        do {
            repair(context)
            if SyncConfig.needsBootstrap() {
                markAllPending(context)
                SyncConfig.markBootstrapped()
            }
            let deviceId = SyncConfig.deviceId()
            var sent: [String: Int64] = [:]
            let body: [String: Any] = [
                "deviceId": deviceId,
                "cursor": SyncConfig.cursor(),
                "tasks": pendingTasks(context, deviceId: deviceId, sent: &sent),
                "tags": pendingTags(context, deviceId: deviceId, sent: &sent),
                "views": [],
            ]
            let response = try await post(config.url, token: config.token, body: body)
            apply(response, context: context, deviceId: deviceId, sent: sent)
            if let cursor = jsonInt(response["cursor"]) {
                SyncConfig.setCursor(cursor)
            }
            try? context.save()
            SyncConfig.rememberOk()
            WidgetSync.refresh(context)
        } catch {
            SyncConfig.rememberError(error.localizedDescription)
        }
    }

    private static func repair(_ context: ModelContext) {
        let projects = fetch(Project.self, context)
        let tags = fetch(Tag.self, context)
        for project in projects {
            if project.syncId.isEmpty {
                project.syncId = UUID().uuidString
                project.pendingSync = true
            }
            if project.updatedAt == .distantPast {
                project.updatedAt = project.createdAt
                project.pendingSync = true
            }
        }
        for tag in tags {
            if tag.syncId.isEmpty {
                tag.syncId = UUID().uuidString
                tag.pendingSync = true
            }
            if tag.updatedAt == .distantPast {
                tag.updatedAt = tag.createdAt
                tag.pendingSync = true
            }
        }
        for task in fetch(TodoTask.self, context) {
            if task.syncKey.isEmpty { task.syncKey = task.uuid.uuidString }
            if task.updatedAt == .distantPast {
                task.updatedAt = task.createdAt
                task.pendingSync = true
            }
            if let name = task.project, task.projectId.isEmpty {
                task.projectId = projects.first { $0.name == name && $0.deletedAt == nil }?.syncId ?? ""
            }
            if task.tagIds.isEmpty, !task.tags.isEmpty {
                task.tagIds = task.tags.compactMap { name in tags.first { $0.name == name && $0.deletedAt == nil }?.syncId }
            }
        }
    }

    private static func markAllPending(_ context: ModelContext) {
        for task in fetch(TodoTask.self, context) where task.deletedAt == nil { task.pendingSync = true }
        for project in fetch(Project.self, context) where project.deletedAt == nil { project.pendingSync = true }
        for tag in fetch(Tag.self, context) where tag.deletedAt == nil { tag.pendingSync = true }
    }

    private static func pendingTasks(_ context: ModelContext, deviceId: String, sent: inout [String: Int64]) -> [[String: Any]] {
        fetch(TodoTask.self, context).filter(\.pendingSync).prefix(400).map { task in
            let projects = fetch(Project.self, context)
            let tags = fetch(Tag.self, context)
            let projectId = task.project.flatMap { name in projects.first { $0.name == name && $0.deletedAt == nil }?.syncId }
            let tagIds = task.tags.compactMap { name in tags.first { $0.name == name && $0.deletedAt == nil }?.syncId }
            task.projectId = projectId ?? ""
            task.tagIds = tagIds
            let updated = millis(task.updatedAt)
            let taskId = task.syncKey.isEmpty ? task.uuid.uuidString : task.syncKey
            sent["task:\(taskId)"] = updated
            let links: [[String: Any]] = task.links.enumerated().map { index, link in
                [
                    "id": link.id.uuidString,
                    "kind": linkKind(link.url),
                    "target": link.url,
                    "display": link.title,
                    "sortOrder": index,
                ]
            }
            return [
                "id": taskId,
                "title": task.title.isEmpty ? "已删除" : task.title,
                "note": task.notes,
                "status": task.done ? 1 : 0,
                "priority": task.priorityRaw,
                "dueAt": task.due.map(millis) as Any? ?? NSNull(),
                "createdAt": millis(task.createdAt),
                "updatedAt": updated,
                "completedAt": task.doneAt.map(millis) as Any? ?? NSNull(),
                "sortOrder": 0,
                "deletedAt": task.deletedAt.map(millis) as Any? ?? NSNull(),
                "projectId": projectId as Any? ?? NSNull(),
                "tagIds": tagIds,
                "links": links,
                "deviceId": task.syncDevice.isEmpty ? deviceId : task.syncDevice,
            ]
        }
    }

    private static func pendingTags(_ context: ModelContext, deviceId: String, sent: inout [String: Int64]) -> [[String: Any]] {
        var rows: [[String: Any]] = []
        for project in fetch(Project.self, context) where project.pendingSync {
            if rows.count >= 400 { break }
            let updated = millis(project.updatedAt)
            sent["tag:\(project.syncId)"] = updated
            rows.append([
                "id": project.syncId,
                "name": project.name,
                "color": String(format: "#%06X", project.colorHex & 0xFFFFFF),
                "kind": "project",
                "updatedAt": updated,
                "deletedAt": project.deletedAt.map(millis) as Any? ?? NSNull(),
                "deviceId": project.syncDevice.isEmpty ? deviceId : project.syncDevice,
            ])
        }
        for tag in fetch(Tag.self, context) where tag.pendingSync {
            if rows.count >= 400 { break }
            let updated = millis(tag.updatedAt)
            sent["tag:\(tag.syncId)"] = updated
            rows.append([
                "id": tag.syncId,
                "name": tag.name,
                "color": "#C7A98C",
                "kind": "tag",
                "updatedAt": updated,
                "deletedAt": tag.deletedAt.map(millis) as Any? ?? NSNull(),
                "deviceId": tag.syncDevice.isEmpty ? deviceId : tag.syncDevice,
            ])
        }
        return rows
    }

    private static func apply(_ response: [String: Any], context: ModelContext, deviceId: String, sent: [String: Int64]) {
        let tags = response["tags"] as? [[String: Any]] ?? []
        for doc in tags {
            if (doc["kind"] as? String) == "project" {
                applyProject(doc, context: context, deviceId: deviceId, sent: sent)
            } else {
                applyTag(doc, context: context, deviceId: deviceId, sent: sent)
            }
        }
        let tasks = response["tasks"] as? [[String: Any]] ?? []
        for doc in tasks { applyTask(doc, context: context, deviceId: deviceId, sent: sent) }
    }

    private static func applyProject(_ doc: [String: Any], context: ModelContext, deviceId: String, sent: [String: Int64]) {
        guard let id = doc["id"] as? String, let updated = jsonInt(doc["updatedAt"]) else { return }
        let local = fetch(Project.self, context).first { $0.syncId == id }
        guard take(local?.updatedAt, pending: local?.pendingSync ?? false, localDevice: local?.syncDevice, doc: doc, deviceId: deviceId, sentAt: sent["tag:\(id)"]) else { return }
        let project = local ?? Project(name: doc["name"] as? String ?? "", colorHex: color(doc["color"] as? String))
        if local == nil { context.insert(project) }
        let previous = project.name
        project.syncId = id
        project.name = (doc["name"] as? String) ?? project.name
        project.colorHex = color(doc["color"] as? String)
        project.updatedAt = date(updated)
        project.deletedAt = jsonInt(doc["deletedAt"]).map(date)
        project.pendingSync = false
        project.syncDevice = doc["deviceId"] as? String ?? ""
        if previous != project.name || project.deletedAt != nil {
            for task in fetch(TodoTask.self, context) where task.projectId == id || task.project == previous {
                task.project = project.deletedAt == nil ? project.name : nil
                task.projectId = project.deletedAt == nil ? id : ""
            }
        }
    }

    private static func applyTag(_ doc: [String: Any], context: ModelContext, deviceId: String, sent: [String: Int64]) {
        guard let id = doc["id"] as? String, let updated = jsonInt(doc["updatedAt"]) else { return }
        let local = fetch(Tag.self, context).first { $0.syncId == id }
        guard take(local?.updatedAt, pending: local?.pendingSync ?? false, localDevice: local?.syncDevice, doc: doc, deviceId: deviceId, sentAt: sent["tag:\(id)"]) else { return }
        let tag = local ?? Tag(name: doc["name"] as? String ?? "")
        if local == nil { context.insert(tag) }
        let previous = tag.name
        tag.syncId = id
        tag.name = (doc["name"] as? String) ?? tag.name
        tag.updatedAt = date(updated)
        tag.deletedAt = jsonInt(doc["deletedAt"]).map(date)
        tag.pendingSync = false
        tag.syncDevice = doc["deviceId"] as? String ?? ""
        if previous != tag.name || tag.deletedAt != nil {
            for task in fetch(TodoTask.self, context) {
                if tag.deletedAt != nil {
                    task.tags.removeAll { $0 == previous }
                    task.tagIds.removeAll { $0 == id }
                } else if let index = task.tags.firstIndex(of: previous) {
                    task.tags[index] = tag.name
                    if !task.tagIds.contains(id) { task.tagIds.append(id) }
                }
            }
        }
    }

    private static func applyTask(_ doc: [String: Any], context: ModelContext, deviceId: String, sent: [String: Int64]) {
        guard let id = doc["id"] as? String, let updated = jsonInt(doc["updatedAt"]) else { return }
        let local = fetch(TodoTask.self, context).first {
            $0.syncKey == id || $0.uuid.uuidString.lowercased() == id.lowercased()
        }
        guard take(local?.updatedAt, pending: local?.pendingSync ?? false, localDevice: local?.syncDevice, doc: doc, deviceId: deviceId, sentAt: sent["task:\(id)"]) else { return }
        let task = local ?? TodoTask(title: doc["title"] as? String ?? "")
        if local == nil {
            if let uuid = UUID(uuidString: id) { task.uuid = uuid }
            task.syncKey = id
            context.insert(task)
        }
        task.syncKey = id
        let projects = fetch(Project.self, context)
        let tags = fetch(Tag.self, context)
        let projectId = (doc["projectId"] as? String) ?? ""
        let tagIds = doc["tagIds"] as? [String] ?? []
        task.title = (doc["title"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? "已删除"
        task.notes = doc["note"] as? String ?? ""
        task.projectId = projectId
        task.project = projects.first { $0.syncId == projectId && $0.deletedAt == nil }?.name
        task.tagIds = tagIds
        task.tags = tagIds.compactMap { tagId in tags.first { $0.syncId == tagId && $0.deletedAt == nil }?.name }
        task.priorityRaw = Int(jsonInt(doc["priority"]) ?? 0)
        task.due = jsonInt(doc["dueAt"]).map(date)
        task.done = (jsonInt(doc["status"]) ?? 0) == 1
        task.doneAt = jsonInt(doc["completedAt"]).map(date)
        if let created = jsonInt(doc["createdAt"]) { task.createdAt = date(created) }
        task.updatedAt = date(updated)
        task.deletedAt = jsonInt(doc["deletedAt"]).map(date)
        task.pendingSync = false
        task.syncDevice = doc["deviceId"] as? String ?? ""
        let links = doc["links"] as? [[String: Any]] ?? []
        task.links = links.map { link in
            var item = TaskLink(url: link["target"] as? String ?? "", title: link["display"] as? String ?? "")
            if let raw = link["id"] as? String, let uuid = UUID(uuidString: raw) { item.id = uuid }
            return item
        }
    }

    private static func take(_ localUpdated: Date?, pending: Bool, localDevice: String?, doc: [String: Any], deviceId: String, sentAt: Int64?) -> Bool {
        guard let localUpdated else { return true }
        let localMs = millis(localUpdated)
        if let sentAt, sentAt == localMs { return true }
        let remoteAt = jsonInt(doc["updatedAt"]) ?? 0
        let remoteDevice = doc["deviceId"] as? String ?? ""
        let existingDevice = pending ? ((localDevice?.isEmpty == false) ? localDevice : deviceId) : localDevice
        return incomingWins(remoteAt, remoteDevice, localMs, existingDevice)
    }

    private static func incomingWins(_ remoteAt: Int64, _ remoteDevice: String, _ localAt: Int64?, _ localDevice: String?) -> Bool {
        guard let localAt else { return true }
        if remoteAt > localAt { return true }
        if remoteAt < localAt { return false }
        if localDevice == nil || localDevice?.isEmpty == true || remoteDevice == localDevice { return true }
        return remoteDevice > (localDevice ?? "")
    }

    private static func post(_ serverUrl: String, token: String, body: [String: Any]) async throws -> [String: Any] {
        guard let url = URL(string: serverUrl + "/v1/sync") else { throw URLError(.badURL) }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.timeoutInterval = 20
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (data, response) = try await URLSession.shared.data(for: request)
        let code = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(code),
              let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw URLError(.badServerResponse)
        }
        return json
    }

    private static func fetch<T: PersistentModel>(_ type: T.Type, _ context: ModelContext) -> [T] {
        (try? context.fetch(FetchDescriptor<T>())) ?? []
    }

    private static func millis(_ date: Date) -> Int64 { Int64((date.timeIntervalSince1970 * 1000).rounded()) }

    private static func date(_ value: Int64) -> Date { Date(timeIntervalSince1970: Double(value) / 1000) }

    private static func jsonInt(_ value: Any?) -> Int64? {
        if value == nil || value is NSNull { return nil }
        if let number = value as? NSNumber { return number.int64Value }
        return nil
    }

    private static func color(_ raw: String?) -> UInt {
        let hex = (raw ?? "").trimmingCharacters(in: CharacterSet(charactersIn: "#"))
        return UInt(hex, radix: 16) ?? 0xC7A98C
    }

    private static func linkKind(_ url: String) -> String {
        let lower = url.lowercased()
        if lower.hasPrefix("http://") || lower.hasPrefix("https://") { return "url" }
        if url.hasSuffix("/") { return "folder" }
        return "file"
    }
}
