package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.model.EsportsMatch
import com.example.model.EsportsOverview
import com.example.model.EsportsStanding
import com.example.ui.theme.CollectorTheme

private val leagues = listOf("id" to "MPL ID", "ph" to "MPL PH", "my" to "MPL MY", "kh" to "MPL KH")
private val views = listOf("Upcoming", "Results", "Standings")

@Composable
internal fun EsportTab(
    overview: EsportsOverview?,
    isLoading: Boolean,
    error: String?,
    onLoad: (String, Boolean) -> Unit,
    onButtonClickSfx: () -> Unit
) {
    val palette = CollectorTheme.colors
    var league by rememberSaveable { mutableStateOf("id") }
    var pickedView by rememberSaveable { mutableStateOf("") }
    val current = overview?.takeIf { it.league.equals(league, true) }
    // Also covers switching league while another one was still loading.
    LaunchedEffect(league, isLoading) {
        if (current == null && !isLoading && error == null) onLoad(league, false)
    }
    val upcoming = remember(current) { current?.matches.orEmpty().filter { it.score1 == null || it.score2 == null } }
    val results = remember(current) { current?.matches.orEmpty().filter { it.score1 != null && it.score2 != null }.asReversed() }
    // Off season there is nothing upcoming, so open on the results instead.
    val view = pickedView.ifBlank { if (upcoming.isEmpty() && results.isNotEmpty()) "Results" else "Upcoming" }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceChips(leagues, leagues.first { it.first == league }, { it.second }) { (code, _) ->
            onButtonClickSfx()
            league = code
            pickedView = ""
            onLoad(code, false)
        }
        ChoiceChips(views, view, { it }) { onButtonClickSfx(); pickedView = it }

        if (current == null) {
            StatusBlock(
                isLoading = isLoading,
                message = if (isLoading) "Loading league data..." else error ?: "No league data yet.",
                onRetry = { onLoad(league, true) }
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (view) {
                    "Standings" -> {
                        items(current.standings) { StandingRow(it) }
                        if (current.standings.isEmpty()) item { StatusBlock(false, "No standings published.") }
                    }
                    else -> {
                        val matches = if (view == "Results") results else upcoming
                        items(matches) { MatchDetail(it) { MatchCard(it) } }
                        if (matches.isEmpty()) item {
                            StatusBlock(false, if (view == "Results") "No results published yet." else "No upcoming matches scheduled.")
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Source: Rone Arena • may be delayed", color = palette.muted, style = MaterialTheme.typography.labelSmall)
                        Text(
                            "Refresh",
                            color = palette.accentPrimary,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.clickable { onButtonClickSfx(); onLoad(league, true) }.padding(8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EsportCard(content: @Composable () -> Unit) {
    val palette = CollectorTheme.colors
    Surface(
        color = palette.cardSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
        content = content
    )
}

@Composable
private fun StandingRow(row: EsportsStanding) {
    val palette = CollectorTheme.colors
    EsportCard {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${row.rank}", color = palette.accentPrimary, fontWeight = FontWeight.Black, modifier = Modifier.width(30.dp))
            Column(Modifier.weight(1f)) {
                Text(row.teamName, color = palette.ink, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                Text("${row.wins}W–${row.losses}L • ${row.gamesWon}–${row.gamesLost} games", color = palette.muted, style = MaterialTheme.typography.labelSmall)
            }
            Text("${row.matchPoints} pts", color = palette.accentPrimary, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
        }
    }
}

@Composable
private fun MatchCard(match: EsportsMatch) {
    val palette = CollectorTheme.colors
    val teamStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
    EsportCard {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(match.dateLabel, color = palette.muted, style = MaterialTheme.typography.labelSmall)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(match.team1, color = palette.ink, style = teamStyle, modifier = Modifier.weight(1f))
                Text(
                    if (match.score1 != null && match.score2 != null) "${match.score1} : ${match.score2}" else "VS",
                    color = palette.accentPrimary,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
                Text(match.team2, color = palette.ink, style = teamStyle, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            }
            Text(
                listOf(match.localTime.ifBlank { match.startAt }, "BO${match.bestOf}", match.status.replaceFirstChar { it.uppercase() }, match.round)
                    .filter { it.isNotBlank() }.joinToString(" • "),
                color = palette.muted,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
