package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightElevatedSurface
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen

internal object DeveloperContact {
    const val NAME = "Maruf Mahady Arnob"
    const val PHONE_DISPLAY = "+8801777205950"
    const val WHATSAPP_URL = "https://wa.me/8801777205950"
    const val EMAIL = "contact@mma.pro.bd"
    const val CONTACT_URL = "https://mma.pro.bd/contact"
}

internal fun openExternalUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val launched = runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
    if (!launched) {
        Toast.makeText(context, "No app found to open link", Toast.LENGTH_SHORT).show()
    }
}

internal fun openContactEmail(context: Context) {
    val mailtoUri = Uri.parse(
        "mailto:${DeveloperContact.EMAIL}?subject=${Uri.encode("LocalShare App Feedback")}",
    )
    val intent = Intent(Intent.ACTION_SENDTO, mailtoUri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val launched = runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
    if (!launched) {
        Toast.makeText(context, "No email app found", Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current

    Scaffold(
        containerColor = MidnightBackground,
        topBar = {
            TopAppBar(
                title = { Text("About LocalShare", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("about_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = PrimaryText,
                    navigationIconContentColor = PrimaryText,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(ElectricBlue.copy(alpha = 0.09f), Color.Transparent),
                            center = Offset(size.width * 0.85f, 0f),
                            radius = size.width * 0.8f,
                        ),
                    )
                }
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = MidnightSurface,
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .drawBehind {
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(ElectricBlue.copy(alpha = 0.13f), Color.Transparent),
                                            center = Offset(size.width * 0.12f, 0f),
                                            radius = size.width * 0.72f,
                                        ),
                                    )
                                }
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        modifier = Modifier.size(42.dp),
                                        shape = RoundedCornerShape(13.dp),
                                        color = ElectricBlue.copy(alpha = 0.15f),
                                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.32f)),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Lan,
                                                contentDescription = null,
                                                tint = ElectricBlue,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = "LocalShare",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = PrimaryText,
                                        )
                                        Text(
                                            text = "Offline Wi-Fi File Sharing & Local Chat",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SecondaryText,
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = ElectricBlue.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
                                ) {
                                    Text(
                                        text = "v${BuildConfig.VERSION_NAME}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricBlue,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            Text(
                                text = "LocalShare turns your Android device into a local web sharing hub. Nearby phones, laptops, or tablets can send, receive, preview, and download files or text straight from a web browser — without internet access, cables, or installing any client app.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SecondaryText,
                            )
                        }
                    }
                }

                item {
                    AboutSectionCard(
                        icon = Icons.Rounded.Info,
                        title = "How It Works",
                    ) {
                        GuideBullet(
                            title = "Local Embedded Server",
                            body = "When started, LocalShare runs an embedded HTTP server on your device's local network address and configured port (default 8080).",
                        )
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.55f))
                        GuideBullet(
                            title = "Zero Client Installation",
                            body = "Other devices only need a browser. Scan the QR code or type the sharing URL to upload files, download shared items, download ZIP archives, preview media/text, or exchange text snippets.",
                        )
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.55f))
                        GuideBullet(
                            title = "Background Reliability",
                            body = "A foreground service notification keeps active transfers alive even when you switch apps or lock the screen.",
                        )
                    }
                }

                item {
                    AboutSectionCard(
                        icon = Icons.Rounded.Wifi,
                        title = "How to Use Wi-Fi Mode",
                        accent = SuccessGreen,
                    ) {
                        GuideStep(1, "Connect this phone and guest devices to the same Wi-Fi network or router.")
                        GuideStep(2, "Choose File Sharing or Chat Mode in Settings -> Interface Mode.")
                        GuideStep(3, "Tap the Power button to start the local HTTP & WebSocket server.")
                        GuideStep(4, "Scan the QR code or open the displayed http://... URL on any browser.")
                        GuideStep(5, "Exchange files, text snippets, or real-time messages without cloud servers.")
                    }
                }

                item {
                    AboutSectionCard(
                        icon = Icons.Rounded.VerifiedUser,
                        title = "Permissions Used",
                    ) {
                        GuideBullet(
                            title = "Internet & Network State",
                            body = "Required to host the local HTTP & WebSocket servers on your Wi-Fi interface and monitor IP changes.",
                        )
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.55f))
                        GuideBullet(
                            title = "Wi-Fi State",
                            body = "Used to detect active Wi-Fi connections and keep local Wi-Fi latency low during transfers and chat.",
                        )
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.55f))
                        GuideBullet(
                            title = "Foreground Service & Wake Lock",
                            body = "Keeps ongoing transfers and live chat sessions stable while LocalShare runs in the background.",
                        )
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.55f))
                        GuideBullet(
                            title = "Notifications (Android 13+)",
                            body = "Displays the persistent server status notification with a quick Stop control.",
                        )
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.55f))
                        GuideBullet(
                            title = "System File Picker & Share Sheet",
                            body = "LocalShare only accesses files you explicitly pick or share into the app — it never requests broad storage permissions.",
                        )
                    }
                }

                item {
                    AboutSectionCard(
                        icon = Icons.Rounded.Security,
                        title = "Privacy, Terms & Policy",
                        accent = SuccessGreen,
                    ) {
                        GuideBullet(
                            title = "100% Local Data — No Cloud",
                            body = "LocalShare has no backend servers, no accounts, no ads, and no analytics tracking. All transfers and chat messages remain strictly inside your local Wi-Fi network.",
                        )
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.55f))
                        GuideBullet(
                            title = "Built-In Protection",
                            body = "Requests from public internet IPs are rejected, filenames and paths are sanitized against path traversal, and you can enable Session Tokens (random or custom), Upload Approval, and per-device Disconnect/Block controls.",
                        )
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.55f))
                        GuideBullet(
                            title = "Terms of Use",
                            body = "You are responsible for the files and text you share and for enabling Session Token protection when operating on shared or untrusted Wi-Fi networks. Temporary staging files can be cleared anytime in Settings -> Storage.",
                        )
                    }
                }

                item {
                    AboutSectionCard(
                        icon = Icons.Rounded.Description,
                        title = "Developer & Contact",
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MidnightElevatedSurface,
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ContactDetailRow(icon = Icons.Rounded.Person, label = "Developer", value = DeveloperContact.NAME)
                                HorizontalDivider(color = BorderSlate.copy(alpha = 0.5f))
                                ContactDetailRow(icon = Icons.Rounded.Phone, label = "Phone / WhatsApp", value = DeveloperContact.PHONE_DISPLAY)
                                HorizontalDivider(color = BorderSlate.copy(alpha = 0.5f))
                                ContactDetailRow(icon = Icons.Rounded.Email, label = "Email", value = DeveloperContact.EMAIL)
                                HorizontalDivider(color = BorderSlate.copy(alpha = 0.5f))
                                ContactDetailRow(icon = Icons.Rounded.Language, label = "Website", value = DeveloperContact.CONTACT_URL)
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AboutContactPill(
                                label = "WhatsApp",
                                icon = Icons.AutoMirrored.Rounded.Chat,
                                accent = SuccessGreen,
                                onClick = { openExternalUrl(context, DeveloperContact.WHATSAPP_URL) },
                                modifier = Modifier.weight(1f),
                            )
                            AboutContactPill(
                                label = "Email",
                                icon = Icons.Rounded.Email,
                                accent = ElectricBlue,
                                onClick = { openContactEmail(context) },
                                modifier = Modifier.weight(1f),
                            )
                            AboutContactPill(
                                label = "Web",
                                icon = Icons.Rounded.Language,
                                accent = ElectricBlue,
                                onClick = { openExternalUrl(context, DeveloperContact.CONTACT_URL) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
    }
}

@Composable
private fun AboutSectionCard(
    icon: ImageVector,
    title: String,
    accent: Color = ElectricBlue,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.size(34.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = PrimaryText,
                    modifier = Modifier.semantics { heading() },
                )
            }
            content()
        }
    }
}

@Composable
private fun GuideBullet(
    title: String,
    body: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = PrimaryText,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = SecondaryText,
        )
    }
}

@Composable
private fun GuideStep(
    step: Int,
    text: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            modifier = Modifier.size(26.dp),
            shape = RoundedCornerShape(8.dp),
            color = SuccessGreen.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.35f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "$step",
                    style = MaterialTheme.typography.labelSmall,
                    color = SuccessGreen,
                )
            }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = SecondaryText,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ContactDetailRow(
    icon: ImageVector,
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ElectricBlue,
            modifier = Modifier.size(16.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = SecondaryText,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = PrimaryText,
            )
        }
    }
}

@Composable
private fun AboutContactPill(
    label: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.11f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.36f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = PrimaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
