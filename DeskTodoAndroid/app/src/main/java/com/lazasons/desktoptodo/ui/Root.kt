package com.lazasons.desktoptodo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

@Composable
fun DeskRoot(model: DeskModel, onNotify: (Boolean) -> Unit, onPinWidget: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val toast = state.toast
    BackHandler(enabled = state.sheet != null || state.viewKey != null) { model.back() }
    LaunchedEffect(toast?.id) {
        val id = toast?.id ?: return@LaunchedEffect
        delay(3200)
        model.dismissToast(id)
    }
    Box(Modifier.fillMaxSize().background(Paper)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Box(Modifier.weight(1f)) {
                when {
                    state.tab == Tab.Settings -> SettingsPage(state, model, onNotify, onPinWidget)
                    state.tab == Tab.Views && state.viewKey == null -> ViewsPage(state, model)
                    else -> {
                        val viewKey = state.viewKey
                        ListPage(
                            state,
                            model,
                            when {
                                state.tab == Tab.Done -> "done"
                                viewKey != null -> viewKey
                                else -> "today"
                            },
                        )
                    }
                }
            }
            BottomBar(state.tab, model::selectTab, model::openAdd)
        }
        if (toast != null) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 92.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ToastBg)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(toast.text, color = ToastInk, fontSize = 13.sp, modifier = Modifier.weight(1f, fill = false))
                if (toast.undo) {
                    Text(
                        "撤销",
                        color = ToastAccent,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(start = 16.dp).clickable { model.undo() },
                    )
                }
            }
        }
        SheetHost(state, model)
    }
}

@Composable
private fun BottomBar(tab: Tab, onTab: (Tab) -> Unit, onAdd: () -> Unit) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding()) {
        Column {
            Box(Modifier.fillMaxWidth().height(1.dp).background(HairlineSoft))
            Row(Modifier.fillMaxWidth().height(62.dp).background(Card), verticalAlignment = Alignment.CenterVertically) {
                NavTab("今天", Icons.Outlined.WbSunny, tab == Tab.Today) { onTab(Tab.Today) }
                NavTab("视图", Icons.Outlined.GridView, tab == Tab.Views) { onTab(Tab.Views) }
                Spacer(Modifier.width(72.dp))
                NavTab("已完成", Icons.Outlined.CheckCircle, tab == Tab.Done) { onTab(Tab.Done) }
                NavTab("设置", Icons.Outlined.Settings, tab == Tab.Settings) { onTab(Tab.Settings) }
            }
        }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-18).dp)
                .size(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Accent)
                .clickable(onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Add, "添加任务", tint = OnAccent, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.NavTab(label: String, icon: ImageVector, on: Boolean, click: () -> Unit) {
    Column(
        Modifier.weight(1f).clickable(onClick = click).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = if (on) AccentDeep else Muted, modifier = Modifier.size(22.dp))
        Text(label, color = if (on) AccentDeep else Muted, fontSize = 11.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}
