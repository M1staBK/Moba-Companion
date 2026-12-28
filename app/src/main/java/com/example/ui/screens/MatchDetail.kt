package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.remote.MobaMetaRepository
import com.example.model.EsportsMatch
import com.example.ui.theme.CollectorTheme
import org.json.JSONArray
import org.json.JSONObject

private fun JSONObject.fieldNames() = keys().asSequence().toList()

/** Every object that has its own "hero" field is treated as one player's line. */
private fun players(v: Any?): List<JSONObject> = when (v) {
    is JSONObject -> if (v.fieldNames().any { it.contains("hero", true) && !it.equals("heroes", true) }) listOf(v)
        else v.fieldNames().flatMap { players(v.opt(it)) }
    is JSONArray -> (0 until v.length()).flatMap { players(v.opt(it)) }
    else -> emptyList()
}

private fun images(v: Any?): List<String> = when (v) {
    is String -> if (v.startsWith("http")) listOf(v) else emptyList()
    is JSONObject -> v.fieldNames().flatMap { images(v.opt(it)) }
    is JSONArray -> (0 until v.length()).flatMap { images(v.opt(it)) }
    else -> emptyList()
}

private fun label(v: Any?): String = when (v) {
    is JSONObject -> v.optString("name")
    null -> ""
    else -> v.toString().takeUnless { it.startsWith("http") || it == "null" }.orEmpty()
}

private fun games(root: JSONObject): List<Any> {
    val data = root.optJSONObject("data") ?: root
    val list = data.optJSONArray("games") ?: return listOf(data)
    return (0 until list.length()).map { list.get(it) }
}

@Composable
internal fun MatchDetail(match: EsportsMatch, card: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.clickable(enabled = match.matchId.isNotBlank()) { open = true }) { card() }
    if (!open) return

    val context = LocalContext.current.applicationContext
    val palette = CollectorTheme.colors
    val result by produceState<Result<JSONObject>?>(null, match.matchId) {
        value = MobaMetaRepository(context).fetchMatchJson(match.league, match.matchId)
    }
    Dialog(onDismissRequest = { open = false }) {
        Surface(color = palette.cardSurface, shape = RoundedCornerShape(20.dp)) {
            LazyColumn(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text("${match.team1}  ${match.score1 ?: ""} : ${match.score2 ?: ""}  ${match.team2}", color = palette.ink)
                    val r = result
                    if (r == null) CircularProgressIndicator()
                    else if (r.isFailure) Text("Details aren't available for this match.", color = palette.muted)
                    else if (players(r.getOrNull()).isEmpty()) Text("No hero stats published for this match.", color = palette.muted)
                }
                result?.getOrNull()?.let { root ->
                    games(root).forEachIndexed { index, game ->
                        item { Text("GAME ${index + 1}", color = palette.accentPrimary) }
                        items(players(game)) { p ->
                            val heroKey = p.fieldNames().first { it.contains("hero", true) }
                            val itemKeys = p.fieldNames().filter { it.contains("item", true) || it.contains("equip", true) }
                            Column {
                                Row {
                                    GameIcon(images(p.opt(heroKey)).firstOrNull().orEmpty(), label(p.opt(heroKey)),
                                        Modifier.size(44.dp), CircleShape)
                                    Spacer(Modifier.width(8.dp))
                                    // Show whatever player stats the league publishes
                                    Text((listOf(label(p.opt(heroKey))) + p.fieldNames()
                                        .filter { it != heroKey && it !in itemKeys }
                                        .mapNotNull { k -> label(p.opt(k)).takeIf { it.isNotBlank() }?.let { "$k $it" } })
                                        .joinToString(" · "), color = palette.ink, style = MaterialTheme.typography.labelMedium)
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    items(itemKeys.flatMap { images(p.opt(it)) }) { url ->
                                        GameIcon(url, "item", Modifier.size(30.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                item { TextButton(onClick = { open = false }) { Text("Close", color = palette.accentPrimary) } }
            }
        }
    }
}
