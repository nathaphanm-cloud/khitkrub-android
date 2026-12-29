package app.khitkrub.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.khitkrub.android.RecentFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    recent: List<RecentFile>,
    draftTitle: String?,
    onNew: () -> Unit,
    onSample: (String) -> Unit,
    onOpen: () -> Unit,
    onRecent: (RecentFile) -> Unit,
    onForget: (RecentFile) -> Unit,
    onDraft: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Color(0xFFF7FAF9)).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxWidth().background(Teal).padding(20.dp)) {
            Text("คิดครับ", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("สวัสดีครับ วันนี้จะคิดอะไรดีครับ?", color = Gold, fontSize = 15.sp)
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Tile(Icons.Filled.GridOn, "สมุดงานเปล่า", Modifier.weight(1f), onNew)
                    Tile(Icons.Filled.FolderOpen, "เปิดไฟล์", Modifier.weight(1f), onOpen)
                }
                Spacer(Modifier.height(12.dp))
                Text("ตัวอย่าง", fontWeight = FontWeight.SemiBold, color = Color(0xFF374151))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("thai" to "ยอดขายร้านกาแฟ", "budget" to "งบประมาณ", "grades" to "คะแนนสอบ").forEach { (id, t) ->
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Color.White).border(1.dp, Color(0xFFD7DEDC), RoundedCornerShape(12.dp)).clickable { onSample(id) }.padding(12.dp)) {
                            Text(t, fontSize = 13.sp, maxLines = 2)
                        }
                    }
                }
                if (draftTitle != null) {
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFFFFF7E0)).clickable { onDraft() }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Restore, null, tint = Color(0xFF9A6B00))
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("กู้คืนงานที่ยังไม่ได้บันทึก", fontWeight = FontWeight.SemiBold)
                            Text("$draftTitle (ฉบับร่าง)", fontSize = 13.sp, color = Color(0xFF6B7280))
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text("ไฟล์ล่าสุด", fontWeight = FontWeight.SemiBold, color = Color(0xFF374151))
                Spacer(Modifier.height(4.dp))
                if (recent.isEmpty()) Text("ยังไม่มีไฟล์ที่เปิดล่าสุด", color = Color(0xFF9CA3AF), modifier = Modifier.padding(vertical = 12.dp))
            }
            items(recent, key = { it.uri }) { f ->
                Row(Modifier.fillMaxWidth().clickable { onRecent(f) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Description, null, tint = Teal)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(SimpleDateFormat("d MMM yyyy HH:mm", Locale("th", "TH")).format(Date(f.openedAt)), fontSize = 12.sp, color = Color(0xFF6B7280))
                    }
                    IconButton(onClick = { onForget(f) }) { Icon(Icons.Filled.Close, "นำออกจากรายการ", tint = Color(0xFF9CA3AF)) }
                }
            }
        }
    }
}

@Composable
private fun Tile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).border(1.dp, Color(0xFFD7DEDC), RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(36.dp), tint = Teal)
        Spacer(Modifier.height(8.dp))
        Text(label, fontWeight = FontWeight.Medium)
    }
}
