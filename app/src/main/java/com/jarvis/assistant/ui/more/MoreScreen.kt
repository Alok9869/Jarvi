package com.jarvis.assistant.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsMotorsports
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.components.Panel
import com.jarvis.assistant.ui.components.ScreenTitle
import com.jarvis.assistant.ui.theme.LocalJarvisColors

data class Module(val route: String, val title: String, val subtitle: String, val icon: ImageVector)

val modules = listOf(
    Module("developer", "Developer", "Projects, learning, tools, API client", Icons.Filled.Code),
    Module("knowledge", "Knowledge", "Notes and vault", Icons.AutoMirrored.Filled.MenuBook),
    Module("lifestyle", "Lifestyle", "Habits and health journal", Icons.Filled.Spa),
    Module("adventure", "Adventure", "Trips and motorcycle", Icons.Filled.SportsMotorsports),
    Module("automations", "Automations", "Rules and routines", Icons.Filled.AutoMode),
    Module("ai", "Advanced AI", "On-device language models", Icons.Filled.Memory),
    Module("memory", "Memory", "What JARVIS remembers", Icons.Filled.Psychology),
    Module("settings", "Settings", "Voice, look, data, privacy", Icons.Filled.Settings),
)

@Composable
fun MoreScreen(onOpen: (String) -> Unit) {
    val c = LocalJarvisColors.current
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) { ScreenTitle("Modules", "Personal OS") }
        items(modules) { m ->
            Panel(onClick = { onOpen(m.route) }) {
                Column {
                    Icon(m.icon, null, tint = c.primary, modifier = Modifier.size(28.dp))
                    androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
                    Text(m.title, style = MaterialTheme.typography.titleMedium)
                    Text(m.subtitle, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, minLines = 2)
                }
            }
        }
    }
}
