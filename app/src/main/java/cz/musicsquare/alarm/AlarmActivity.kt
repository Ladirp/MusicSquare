package cz.musicsquare.alarm

import cz.musicsquare.R
import cz.musicsquare.str

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cz.musicsquare.ui.theme.MusicSquareTheme
import java.text.DateFormat
import java.util.Date

/** Obrazovka zvonícího budíku (i na zamčeném telefonu): Zastavit / Odložit. */
class AlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (savedInstanceState == null) AlarmReceiver.ensurePlaying(this)

        setContent {
            MusicSquareTheme {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Filled.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 16.dp))
                    Text(
                        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date()),
                        style = MaterialTheme.typography.displayLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(str(R.string.alarm_ringing), style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground)
                    Spacer(Modifier.height(48.dp))
                    Button(onClick = { send(AlarmReceiver.ACTION_STOP) }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                        Text(str(R.string.alarm_stop), style = MaterialTheme.typography.titleLarge)
                    }
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton(onClick = { send(AlarmReceiver.ACTION_SNOOZE) }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                        Text(str(R.string.alarm_snooze, AlarmReceiver.SNOOZE_MIN))
                    }
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton(onClick = {
                        // Nechat hrát a otevřít aplikaci
                        AlarmReceiver.cancelNotification(this@AlarmActivity)
                        startActivity(Intent(this@AlarmActivity, cz.musicsquare.MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(str(R.string.alarm_keep_playing))
                    }
                }
            }
        }
    }

    private fun send(action: String) {
        sendBroadcast(Intent(this, AlarmReceiver::class.java).setAction(action))
        finish()
    }
}
