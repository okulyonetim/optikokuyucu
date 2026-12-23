package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.R
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing

@Composable
fun SchoolLoginScreen(
    username: String,
    onUsernameChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    working: Boolean,
    errorMessage: String,
    onSubmit: () -> Unit
) {
    var passwordVisible by remember { mutableStateOf(false) }
    val canSubmit = !working && username.isNotBlank() && password.isNotBlank()
    val colors = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = OptikSpacing.xl, vertical = 40.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Column(modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(OptikSpacing.lg)) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_artwork),
                contentDescription = null,
                modifier = Modifier.size(72.dp).clip(OptikShape.lg),
                contentScale = ContentScale.Fit
            )
            Column(
                modifier = Modifier.padding(bottom = OptikSpacing.md),
                verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
            ) {
                Text("Optik Okuyucu", style = MaterialTheme.typography.displayMedium)
                Text(
                    "Okul Yönetim hesabınla giriş yap; öğrenci, sınıf ve veli bilgileri kendiliğinden gelsin.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant
                )
            }

            ProductTextField(
                modifier = Modifier.fillMaxWidth(),
                value = username,
                onValueChange = onUsernameChange,
                enabled = !working,
                singleLine = true,
                label = { Text("Kullanıcı adı") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next
                ),
                shape = OptikShape.md
            )

            ProductTextField(
                modifier = Modifier.fillMaxWidth(),
                value = password,
                onValueChange = onPasswordChange,
                enabled = !working,
                singleLine = true,
                label = { Text("Şifre") },
                visualTransformation = if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    ProductBarAction(
                        if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        if (passwordVisible) "Şifreyi gizle" else "Şifreyi göster",
                        enabled = !working
                    ) { passwordVisible = !passwordVisible }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (canSubmit) onSubmit()
                    }
                ),
                shape = OptikShape.md
            )

            if (errorMessage.isNotBlank()) ProductNotice(errorMessage, tone = ProductBadgeTone.RED)

            ProductPrimaryButton(
                text = if (working) "Giriş yapılıyor…" else "Giriş yap",
                onClick = onSubmit,
                modifier = Modifier.fillMaxWidth(),
                enabled = canSubmit
            )
            Text(
                "Şifren uygulamada saklanmaz. Oturumun internet yokken de açık kalır.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}
