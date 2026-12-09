package io.nekohasekai.sfa.compose.screen.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.nekohasekai.sfa.R
import io.nekohasekai.sfa.compose.LineChart

private val TrafficCardSurface = Color(0xFF10263B)
private val TrafficCardBorder = Color(0xFF244966)
private val TrafficBlue = Color(0xFF65C5FF)
private val TrafficMuted = Color(0xFFA8C1D5)

@Composable
fun DownloadTrafficCard(
    downlink: String,
    downlinkTotal: String,
    downlinkHistory: List<Float>,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = TrafficCardSurface,
        ),
        border = BorderStroke(1.dp, TrafficCardBorder),
        elevation = CardDefaults.cardElevation(
            defaultElevation = 3.dp,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 190.dp)
                .padding(18.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = TrafficBlue,
                )

                Spacer(modifier = Modifier.width(10.dp))

                Text(
                    text = stringResource(R.string.download),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFEAF5FF),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = downlink,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFF2F8FF),
            )

            Text(
                text = downlinkTotal,
                style = MaterialTheme.typography.bodyMedium,
                color = TrafficMuted,
            )

            Spacer(modifier = Modifier.weight(1f))

            LineChart(
                data = downlinkHistory,
                lineColor = TrafficBlue,
                animate = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            )
        }
    }
}