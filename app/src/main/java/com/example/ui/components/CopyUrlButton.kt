package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.SuccessGreen
import kotlinx.coroutines.delay

@Composable
fun CopyUrlButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var recentlyCopied by remember { mutableStateOf(false) }

    LaunchedEffect(recentlyCopied) {
        if (recentlyCopied) {
            delay(1800L)
            recentlyCopied = false
        }
    }

    Button(
        onClick = {
            recentlyCopied = true
            onClick()
        },
        enabled = enabled,
        modifier = modifier
            .height(48.dp)
            .testTag("copy_url_button"),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (recentlyCopied) SuccessGreen else ElectricBlue,
            contentColor = MidnightBackground,
        ),
    ) {
        AnimatedContent(
            targetState = recentlyCopied,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "copy_icon_anim",
        ) { copied ->
            Icon(
                imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                contentDescription = stringResource(R.string.cd_copy_url),
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (recentlyCopied) "Copied" else "Copy")
    }
}
