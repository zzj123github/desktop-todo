import SwiftUI
import SwiftData

@MainActor
enum TaskActions {
    static func toggle(_ task: TodoTask, context: ModelContext) {
        task.done.toggle()
        task.doneAt = task.done ? .now : nil
        SyncTouch.mark(task)
        try? context.save()
        if task.done { Haptic.success() } else { Haptic.light() }
        Notifications.schedule(for: task)
        WidgetSync.refresh(context)
        SyncCenter.poke(context)
    }

    static func delete(_ task: TodoTask, context: ModelContext, toast: ToastCenter) {
        let title = task.title
        task.deletedAt = .now
        SyncTouch.mark(task)
        Notifications.cancel(task)
        try? context.save()
        WidgetSync.refresh(context)
        SyncCenter.poke(context)
        toast.show("已删除「\(title)」") {
            task.deletedAt = nil
            SyncTouch.mark(task)
            try? context.save()
            Notifications.schedule(for: task)
            WidgetSync.refresh(context)
            SyncCenter.poke(context)
        }
    }
}