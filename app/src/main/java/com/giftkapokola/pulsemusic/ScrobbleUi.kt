package com.giftkapokola.pulsemusic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedBorderColor = PulsePink,
    unfocusedBorderColor = Color.White.copy(alpha = .3f),
    focusedLabelColor = PulsePink,
    unfocusedLabelColor = Color.Gray,
    cursorColor = PulsePink
)

/** Send your plays to ListenBrainz and/or Last.fm. */
@Composable
fun ScrobblePage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { Scrobbler.load(ctx) }

    var token by remember { mutableStateOf("") }
    var lbMsg by remember { mutableStateOf("") }
    var lbBusy by remember { mutableStateOf(false) }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var fmMsg by remember { mutableStateOf("") }
    var fmBusy by remember { mutableStateOf(false) }

    PageFrame(vm, "Scrobbling", onBack) {
        PageCard {
            Text(
                "Send the songs you listen to, with the time you played them, to your ListenBrainz or Last.fm profile. " +
                    "Nothing is sent until you connect an account. Plays made offline are kept on the phone and sent later.",
                color = Color.Gray, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 12.dp)
            )
        }
        Spacer(Modifier.height(12.dp))

        // ---- ListenBrainz ----
        PageCard {
            Text("ListenBrainz", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 12.dp))
            if (Scrobbler.lbUser.isNotEmpty()) {
                Text("Connected as ${Scrobbler.lbUser}", color = PulsePink, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { Scrobbler.disconnectListenBrainz(ctx); lbMsg = "" }) { Text("Disconnect") }
            } else {
                Text(
                    "Open listenbrainz.org, sign in, go to Settings, and copy your user token. Paste it here.",
                    color = Color.Gray, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                )
                OutlinedTextField(
                    value = token, onValueChange = { token = it }, label = { Text("User token") },
                    singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(enabled = !lbBusy, onClick = {
                    lbBusy = true; lbMsg = ""
                    scope.launch {
                        val err = Scrobbler.connectListenBrainz(ctx, token)
                        lbBusy = false
                        if (err == null) token = "" else lbMsg = err
                    }
                }) { Text(if (lbBusy) "Checking..." else "Connect") }
                if (lbMsg.isNotEmpty()) Text(lbMsg, color = Color(0xFFFF8A80), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(12.dp))
        }
        Spacer(Modifier.height(12.dp))

        // ---- Last.fm ----
        PageCard {
            Text("Last.fm", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 12.dp))
            if (!Scrobbler.lastfmAvailable) {
                Text(
                    "Last.fm is not turned on in this version of Pulse yet.",
                    color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)
                )
            } else if (Scrobbler.lfmUser.isNotEmpty()) {
                Text("Connected as ${Scrobbler.lfmUser}", color = PulsePink, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { Scrobbler.disconnectLastFm(ctx); fmMsg = "" }) { Text("Disconnect") }
            } else {
                Text(
                    "Sign in with your Last.fm username and password. Pulse uses the password once and does not save it.",
                    color = Color.Gray, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                )
                OutlinedTextField(
                    value = user, onValueChange = { user = it }, label = { Text("Username") },
                    singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pass, onValueChange = { pass = it }, label = { Text("Password") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    colors = fieldColors(), modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(enabled = !fmBusy, onClick = {
                    fmBusy = true; fmMsg = ""
                    scope.launch {
                        val err = Scrobbler.connectLastFm(ctx, user, pass)
                        fmBusy = false
                        pass = ""
                        if (err == null) user = "" else fmMsg = err
                    }
                }) { Text(if (fmBusy) "Signing in..." else "Sign in") }
                if (fmMsg.isNotEmpty()) Text(fmMsg, color = Color(0xFFFF8A80), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(12.dp))
        }

        val connected = Scrobbler.lbUser.isNotEmpty() || Scrobbler.lfmUser.isNotEmpty()
        if (connected) {
            Spacer(Modifier.height(12.dp))
            PageCard {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (Scrobbler.pending == 0) "All plays are sent" else "${Scrobbler.pending} plays waiting to send",
                            color = Color.White, fontSize = 15.sp
                        )
                        if (Scrobbler.notice.isNotEmpty()) Text(Scrobbler.notice, color = Color(0xFFFF8A80), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                    OutlinedButton(enabled = Scrobbler.pending > 0, onClick = { Scrobbler.flush(ctx) }) { Text("Send now") }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
