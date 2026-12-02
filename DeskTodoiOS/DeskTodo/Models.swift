import Foundation
import SwiftData

struct TaskLink: Codable, Identifiable, Hashable {
    var id = UUID()
    var url: String
    var title: String
}

@Model
final class Project {
    var name: String
    var colorHex: UInt
    var createdAt: Date
    var syncId: String = ""
    var updatedAt: Date = Date.distantPast
    var deletedAt: Date? = nil
    var pendingSync: Bool = false
    var syncDevice: String = ""
    init(name: String, colorHex: UInt, createdAt: Date = .now) {
        self.name = name
        self.colorHex = colorHex
        self.createdAt = createdAt
        self.syncId = UUID().uuidString
        self.updatedAt = createdAt
        self.pendingSync = true
        self.syncDevice = ""
    }
}

@Model
final class Tag {
    var name: String
    var createdAt: Date
    var syncId: String = ""
    var updatedAt: Date = Date.distantPast
    var deletedAt: Date? = nil
    var pendingSync: Bool = false
    var syncDevice: String = ""
    init(name: String, createdAt: Date = .now) {
        self.name = name
        self.createdAt = createdAt
        self.syncId = UUID().uuidString
        self.updatedAt = createdAt
        self.pendingSync = true
        self.syncDevice = ""
    }
}

@Model
final class TodoTask {
    var uuid: UUID
    var title: String
    var notes: String
    var project: String?
    var tags: [String]
    var priorityRaw: Int
    var due: Date?
    var links: [TaskLink]
    var done: Bool
    var doneAt: Date?
    var createdAt: Date
    var syncKey: String = ""
    var projectId: String = ""
    var tagIds: [String] = []
    var updatedAt: Date = Date.distantPast
    var deletedAt: Date? = nil
    var pendingSync: Bool = false
    var syncDevice: String = ""

    init(title: String, notes: String = "", project: String? = nil,
         tags: [String] = [], priority: Priority = .none, due: Date? = nil,
         links: [TaskLink] = [], done: Bool = false, createdAt: Date = .now) {
        self.uuid = UUID()
        self.title = title
        self.notes = notes
        self.project = project
        self.tags = tags
        self.priorityRaw = priority.rawValue
        self.due = due
        self.links = links
        self.done = done
        self.doneAt = done ? createdAt : nil
        self.createdAt = createdAt
        self.syncKey = self.uuid.uuidString
        self.projectId = ""
        self.tagIds = []
        self.updatedAt = createdAt
        self.pendingSync = true
        self.syncDevice = ""
    }

    var priority: Priority {
        get { Priority(rawValue: priorityRaw) ?? .none }
        set { priorityRaw = newValue.rawValue }
    }

    func isOverdue(_ now: Date = .now) -> Bool {
        guard let due, !done else { return false }
        return due < now
    }
}