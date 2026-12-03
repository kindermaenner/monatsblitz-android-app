package de.kindermaenner.monatsblitz.ui.crosstable.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import de.kindermaenner.monatsblitz.domain.model.GameResult

data class ResultCellParams(
    val value: String,
    val enabled: Boolean,
    val player1Name: String = "",
    val player2Name: String = "",
    val round: Int = 1,
    val isDirty: Boolean = false,
    val showDetailedSyncIndicator: Boolean = false,
    val readOnly: Boolean = false
)

@Composable
fun ResultCell(
    params: ResultCellParams,
    onResultSelected: (GameResult) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    val isDiagonal = !params.enabled || params.value == "x"

    val cellModifier = Modifier.resultCellModifier(
        isDiagonal = isDiagonal,
        value = params.value,
        readOnly = params.readOnly,
        onClick = { showDialog = true }
    )

    Box(
        modifier = cellModifier,
        contentAlignment = Alignment.Center
    ) {
        if (isDiagonal) {
            Text(
                text = "✕",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
        } else {
            val (textColor, fontWeight) = getResultTextStyle(params.value)

            Text(
                text = params.value,
                fontSize = 14.sp,
                fontWeight = fontWeight,
                color = textColor,
                textAlign = TextAlign.Center
            )

            if (params.showDetailedSyncIndicator && params.value.isNotBlank() && params.value != " ") {
                val dotColor = if (params.isDirty) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    androidx.compose.ui.graphics.Color(0xFF2E7D32)
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }
    }

    if (showDialog) {
        ResultPickerDialog(
            params = params,
            onResultSelected = {
                onResultSelected(it)
                showDialog = false
            },
            onDismiss = { showDialog = false }
        )
    }
}

@Composable
private fun Modifier.resultCellModifier(
    isDiagonal: Boolean,
    value: String,
    readOnly: Boolean,
    onClick: () -> Unit
): Modifier {
    if (isDiagonal) {
        return this
            .size(44.dp)
            .padding(1.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    }

    val base = this
        .size(44.dp)
        .padding(1.dp)
        .clip(RoundedCornerShape(4.dp))
        .border(
            width = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
            shape = RoundedCornerShape(4.dp)
        )
        .background(
            if (value.isNotBlank() && value != " ")
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            else
                MaterialTheme.colorScheme.surface
        )

    return if (!readOnly) base.clickable(onClick = onClick) else base
}

@Composable
private fun getResultTextStyle(value: String): Pair<androidx.compose.ui.graphics.Color, FontWeight> {
    return when (value) {
        GameResult.Win.displayName, GameResult.ForfeitWin.displayName ->
            MaterialTheme.colorScheme.primary to FontWeight.Bold
        GameResult.Remis.displayName, GameResult.ForfeitDraw.displayName ->
            MaterialTheme.colorScheme.onSurface to FontWeight.SemiBold
        GameResult.Loss.displayName, GameResult.ForfeitLoss.displayName ->
            MaterialTheme.colorScheme.onSurfaceVariant to FontWeight.Normal
        else ->
            MaterialTheme.colorScheme.onSurface to FontWeight.Normal
    }
}

@Composable
private fun ResultPickerDialog(
    params: ResultCellParams,
    onResultSelected: (GameResult) -> Unit,
    onDismiss: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val windowHeightDp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp().value }
    val isCompactHeight =
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE || windowHeightDp < 480
    val hasExistingResult = params.value.isNotBlank() && params.value != " "

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = !isCompactHeight),
        modifier = if (isCompactHeight) {
            Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth(0.94f)
                .padding(vertical = 8.dp)
        } else {
            Modifier
        },
        title = {
            if (isCompactHeight) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Ergebnis eintragen (R${params.round})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (params.player1Name.isNotBlank() && params.player2Name.isNotBlank()) {
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "${params.player1Name}  vs.  ${params.player2Name}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Column {
                    Text(
                        text = "Ergebnis eintragen (R${params.round})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (params.player1Name.isNotBlank() && params.player2Name.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${params.player1Name}  vs.  ${params.player2Name}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 8.dp else 12.dp)
            ) {
                if (isCompactHeight) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        RegularResultsSection(
                            player1Name = params.player1Name,
                            onResultSelected = onResultSelected,
                            modifier = Modifier.weight(1f)
                        )
                        ForfeitResultsSection(
                            onResultSelected = onResultSelected,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    RegularResultsSection(
                        player1Name = params.player1Name,
                        onResultSelected = onResultSelected,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ForfeitResultsSection(
                        onResultSelected = onResultSelected,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (hasExistingResult) {
                        Spacer(modifier = Modifier.height(4.dp))
                        ResetResultButton(
                            onReset = { onResultSelected(GameResult.Open) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (isCompactHeight) {
                TextButton(onClick = onDismiss) {
                    Text("Abbrechen")
                }
            }
        },
        dismissButton = {
            if (isCompactHeight) {
                if (hasExistingResult) {
                    ResetResultButton(onReset = { onResultSelected(GameResult.Open) })
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Abbrechen")
                }
            }
        }
    )
}

@Composable
private fun RegularResultsSection(
    player1Name: String,
    onResultSelected: (GameResult) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Ergebnis für $player1Name",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { onResultSelected(GameResult.Win) },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "1",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Sieg",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            FilledTonalButton(
                onClick = { onResultSelected(GameResult.Remis) },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "½",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Remis",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = { onResultSelected(GameResult.Loss) },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "0",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Niederlage",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ForfeitResultsSection(
    onResultSelected: (GameResult) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Kampflos",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onResultSelected(GameResult.ForfeitWin) },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "+",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "kl. Sieg",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = { onResultSelected(GameResult.ForfeitDraw) },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "=",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "kl. Remis",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = { onResultSelected(GameResult.ForfeitLoss) },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "-",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "kl. Niederlage",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ResetResultButton(
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    TextButton(
        onClick = onReset,
        colors = ButtonDefaults.textButtonColors(
            contentColor = MaterialTheme.colorScheme.error
        ),
        modifier = modifier
    ) {
        Icon(
            Icons.Default.Delete,
            contentDescription = null,
            modifier = Modifier.padding(end = 4.dp)
        )
        Text(
            text = "Ergebnis zurücksetzen / löschen",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
