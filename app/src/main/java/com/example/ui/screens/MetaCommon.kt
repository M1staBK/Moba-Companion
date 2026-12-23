package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ui.components.rememberMlbbSquareImageRequest
import com.example.ui.theme.CollectorTheme

/** Text colour that stays readable on the theme's button colour, including the gold themes. */
@Composable
internal fun onButtonColor(): Color =
    if (CollectorTheme.colors.buttonPrimary.luminance() > 0.45f) Color(0xFF1A1200) else Color.White

/** A game picture, or the first letter of its name when there is none. */
@Composable
internal fun GameIcon(url: String, name: String, modifier: Modifier, shape: Shape = RoundedCornerShape(12.dp)) {
    val palette = CollectorTheme.colors
    Box(modifier.clip(shape).background(palette.frostSurface), contentAlignment = Alignment.Center) {
        if (url.isNotBlank()) {
            AsyncImage(
                model = rememberMlbbSquareImageRequest(url),
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(name.take(1), color = palette.accentPrimary, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun SearchField(value: String, onValueChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    val palette = CollectorTheme.colors
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        placeholder = { Text(hint, color = palette.muted) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = palette.muted) },
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = palette.cardSurface,
            unfocusedContainerColor = palette.cardSurface,
            focusedBorderColor = palette.accentPrimary,
            unfocusedBorderColor = palette.border,
            focusedTextColor = palette.ink,
            unfocusedTextColor = palette.ink
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
internal fun <T> ChoiceChips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val palette = CollectorTheme.colors
    val onButton = onButtonColor()
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options) { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(label(option), maxLines = 1) },
                shape = RoundedCornerShape(50),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.buttonPrimary,
                    selectedLabelColor = onButton,
                    containerColor = palette.cardSurface,
                    labelColor = palette.ink
                ),
                border = BorderStroke(1.dp, palette.border)
            )
        }
    }
}

/** Spinner while loading, otherwise the message with an optional retry button. */
@Composable
internal fun StatusBlock(isLoading: Boolean, message: String, onRetry: (() -> Unit)? = null) {
    val palette = CollectorTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isLoading) CircularProgressIndicator(color = palette.accentPrimary)
        Text(message, color = palette.muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        if (!isLoading && onRetry != null) {
            Row {
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.buttonPrimary, contentColor = onButtonColor())
                ) { Text("Retry") }
            }
        }
    }
}
