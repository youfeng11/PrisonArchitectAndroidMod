package com.paradoxplaza.prisonarchitect.patools.workshop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.paradoxplaza.prisonarchitect.patools.R

@Composable
internal fun WorkshopImage(
    model: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    var loaded by remember(model) { mutableStateOf(false) }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        if (!loaded) Icon(painterResource(R.drawable.ms_extension_24), null, Modifier.size(36.dp),
            tint = MaterialTheme.colorScheme.outline)
        AsyncImage(model = model, contentDescription = contentDescription, modifier = Modifier.fillMaxSize(),
            contentScale = contentScale, onSuccess = { loaded = true }, onError = { loaded = false })
    }
}
