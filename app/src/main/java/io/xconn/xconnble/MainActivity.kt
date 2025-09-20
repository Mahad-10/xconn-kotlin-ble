package io.xconn.xconnble

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import io.xconn.wampproto.serializers.CBORSerializer
import io.xconn.xconn.Session
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    companion object {
        private const val REQUEST_CODE_PERMISSIONS = 1

        private val REQUIRED_PERMISSIONS = arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
    }

    private lateinit var matchedUuidTextView: TextView
    private lateinit var bleManager: BleManager
    private var blePeer: BlePeer? = null

    private val peerDeferred = CompletableDeferred<BlePeer>()

    suspend fun awaitPeer(): BlePeer = peerDeferred.await()


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        matchedUuidTextView = findViewById(R.id.matchedUuidTextView)

        if (allPermissionsGranted()) {
            startBluetoothFlow()
        } else {
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_CODE_PERMISSIONS)
        }
    }

    private fun allPermissionsGranted(): Boolean {
        return REQUIRED_PERMISSIONS.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun startBluetoothFlow() {
        bleManager = BleManager(this)

        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.BLUETOOTH_SCAN
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            // TODO: Consider calling
            //    ActivityCompat#requestPermissions
            // here to request the missing permissions, and then overriding
            //   public void onRequestPermissionsResult(int requestCode, String[] permissions,
            //                                          int[] grantResults)
            // to handle the case where the user grants the permission. See the documentation
            // for ActivityCompat#requestPermissions for more details.
            return
        }
        bleManager.startScan()

        lifecycleScope.launch {
            matchedUuidTextView.text = "Connecting..."
            val peer = bleManager.awaitPeer()

            matchedUuidTextView.text = "Connected. Joining WAMP..."

            val base = join(peer, "realm1", CBORSerializer())
            val session = Session(base)

            matchedUuidTextView.text = "WAMP session ready: ${base.id()}"

            // Test call
            val result = session.call("test").await()
            matchedUuidTextView.text = "Call result: $result"

            blePeer = peer
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_PERMISSIONS && allPermissionsGranted()) {
            startBluetoothFlow()
        } else {
            Toast.makeText(this, "Permissions not granted", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        bleManager.cleanup()
        super.onDestroy()
    }
}
