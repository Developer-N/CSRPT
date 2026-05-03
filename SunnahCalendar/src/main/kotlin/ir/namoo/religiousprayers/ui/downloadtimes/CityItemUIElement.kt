package ir.namoo.religiousprayers.ui.downloadtimes

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.byagowi.persiancalendar.R

@Composable
fun CityItemUIElement(
    city: CityItemState, searchText: String, download: () -> Unit, modifier: Modifier = Modifier,
) {
    val downloadActionLabel = stringResource(
        id = if (city.isDownloaded) R.string.downloaded else R.string.download,
    )
    val containerColor by animateColorAsState(
        targetValue = if (city.isSelected) MaterialTheme.colorScheme.primaryContainer else CardDefaults.elevatedCardColors().containerColor,
        label = "containerColor",
        animationSpec = tween(),
    )
    val contentColor by animateColorAsState(
        targetValue = if (city.isSelected) MaterialTheme.colorScheme.onPrimaryContainer else CardDefaults.elevatedCardColors().contentColor,
        label = "contentColor",
        animationSpec = tween(),
    )
    ElevatedCard(
        modifier = modifier,
        onClick = download,
        enabled = !city.isDownloading,
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val cityName = highlightSearchText(
                fullText = city.name,
                searchText = searchText,
                highlightedColor = if (city.isSelected) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
            Text(
                text = cityName,
                modifier = Modifier
                    .weight(4f)
                    .padding(horizontal = 4.dp),
                fontWeight = FontWeight.SemiBold,
                fontSize = MaterialTheme.typography.titleMedium.fontSize,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = city.lastUpdate, modifier = Modifier.weight(5f),
                fontWeight = FontWeight.SemiBold,
                fontSize = MaterialTheme.typography.titleMedium.fontSize,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier.width(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (city.isDownloading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        strokeCap = StrokeCap.Round,
                    )
                } else {
                    IconButton(
                        onClick = download,
                    ) {
                        Icon(
                            imageVector = if (city.isDownloaded) Icons.Filled.DownloadDone else Icons.Filled.CloudDownload,
                            contentDescription = downloadActionLabel,
                            tint = if (city.isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun highlightSearchText(
    fullText: String,
    searchText: String,
    highlightedColor: Color,
): AnnotatedString {
    val matchIndex = fullText.indexOf(searchText, ignoreCase = true)
    if (searchText.isBlank() || matchIndex == -1) return AnnotatedString(fullText)

    return buildAnnotatedString {
        append(fullText.substring(0, matchIndex))
        withStyle(
            style = SpanStyle(
                fontWeight = FontWeight.Bold,
                color = highlightedColor,
            ),
        ) {
            append(fullText.substring(matchIndex, matchIndex + searchText.length))
        }
        append(fullText.substring(matchIndex + searchText.length))
    }
}
