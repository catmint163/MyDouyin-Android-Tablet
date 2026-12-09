package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors

@Composable
internal fun DesktopMediaCard(
    source: String,
    cover: String,
    title: String,
    metadata: String,
    onClick: () -> Unit,
    ratio: Float = 4f / 3f,
    likes: String? = null,
    duration: String? = null,
    publishedDate: String? = null,
    secondaryMetadata: String? = null
) {
    val colors = LocalCupertinoColors.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(ratio).clip(shape).background(colors.secondaryBackground)) {
            AsyncImage(
                model = if (source.isBlank()) cover.takeIf { it.isNotBlank() } else CoreManager.imageUrl(source, cover),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            if (likes != null || duration != null) {
                Row(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                        .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (likes != null) {
                        Row(
                            modifier = Modifier.semantics { contentDescription = "点赞 $likes" },
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.FavoriteBorder, null, Modifier.size(14.dp), tint = Color.White)
                            Text(likes, color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (duration != null) {
                        Text(duration, color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Text(
            title,
            color = colors.label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (metadata.isNotBlank() || publishedDate == null) {
                Text(
                    metadata, modifier = Modifier.weight(1f, fill = false), color = colors.secondaryLabel,
                    style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (publishedDate != null) {
                Text(
                    if (metadata.isBlank()) publishedDate else "· $publishedDate",
                    color = colors.secondaryLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1
                )
            }
        }
        if (!secondaryMetadata.isNullOrBlank()) Text(secondaryMetadata,
            color = colors.secondaryLabel, style = MaterialTheme.typography.labelSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
