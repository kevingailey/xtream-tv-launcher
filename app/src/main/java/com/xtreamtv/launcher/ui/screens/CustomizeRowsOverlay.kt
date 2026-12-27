package com.xtreamtv.launcher.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.xtreamtv.launcher.data.model.HomeRowConfig
import com.xtreamtv.launcher.ui.theme.TvColors

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CustomizeRowsOverlay(
    rows: List<HomeRowConfig>,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onResetToDefault: () -> Unit,
    onClose: () -> Unit
) {
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { initialFocus.requestFocus() } }
    BackHandler { onClose() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Background.copy(alpha = 0.96f))
            .padding(horizontal = 48.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .clip(RoundedCornerShape(16.dp))
                .background(TvColors.Surface)
                .border(1.dp, TvColors.CardBorder, RoundedCornerShape(16.dp))
                .padding(24.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text("Customize Home Rows", color = TvColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Reorder or hide rows shown on the Home screen", color = TvColors.TextMuted, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RowCtrlBtn("Reset", onClick = onResetToDefault)
                    Button(
                        onClick = onClose,
                        colors = ButtonDefaults.colors(
                            containerColor = TvColors.HuluGreen,
                            contentColor = TvColors.Background,
                            focusedContainerColor = TvColors.FocusRing,
                            focusedContentColor = TvColors.Background
                        ),
                        modifier = Modifier.focusRequester(initialFocus)
                    ) { Text("Done", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
            }
            Spacer(Modifier.height(14.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(340.dp)) {
                itemsIndexed(rows, key = { _, r -> r.id }) { idx, row ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(TvColors.Background.copy(alpha = 0.6f))
                            .border(1.dp, TvColors.CardBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = row.title,
                                color = if (row.isHidden) TvColors.TextMuted else TvColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text("${row.itemCount} items${if (row.isHidden) " · Hidden" else ""}", color = TvColors.TextMuted, fontSize = 11.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RowCtrlBtn("▲") { if (idx > 0) onMoveUp(row.id) }
                            RowCtrlBtn("▼") { if (idx < rows.lastIndex) onMoveDown(row.id) }
                            RowCtrlBtn(if (row.isHidden) "Show" else "Hide") { onToggleVisibility(row.id) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RowCtrlBtn(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.colors(
            containerColor = TvColors.SurfaceElevated,
            contentColor = TvColors.TextPrimary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        )
    ) { Text(label, fontSize = 12.sp) }
}
