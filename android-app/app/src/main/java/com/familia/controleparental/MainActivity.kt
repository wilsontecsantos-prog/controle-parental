package com.familia.controleparental

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.security.MessageDigest

class MainActivity : Activity() {
    private lateinit var consentCheckBox: CheckBox
    private lateinit var monitoringStatus: TextView
    private lateinit var batteryValue: TextView
    private lateinit var locationValue: TextView
    private lateinit var inviteCodeInput: EditText
    private lateinit var linkStatus: TextView
    private lateinit var locationManager: LocationManager
    private lateinit var auth: FirebaseAuth
    private lateinit var firestore: FirebaseFirestore
    private val preferences by lazy {
        getSharedPreferences("secure_device_link", MODE_PRIVATE)
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val percentage = if (level >= 0 && scale > 0) level * 100 / scale else 0
            batteryValue.text = getString(R.string.battery_value, percentage)
            if (consentCheckBox.isChecked) uploadDeviceStatus(percentage)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        locationManager = getSystemService(LocationManager::class.java)
        auth = FirebaseAuth.getInstance()
        firestore = FirebaseFirestore.getInstance()
        consentCheckBox = findViewById(R.id.consentCheckBox)
        monitoringStatus = findViewById(R.id.monitoringStatus)
        batteryValue = findViewById(R.id.batteryValue)
        locationValue = findViewById(R.id.locationValue)
        inviteCodeInput = findViewById(R.id.inviteCodeInput)
        linkStatus = findViewById(R.id.linkStatus)
        showSavedLink()

        consentCheckBox.setOnCheckedChangeListener { _, accepted ->
            monitoringStatus.setText(
                if (accepted) R.string.status_authorized else R.string.status_not_authorized
            )
        }

        findViewById<Button>(R.id.locationButton).setOnClickListener {
            if (!consentCheckBox.isChecked) {
                Toast.makeText(this, R.string.consent_required, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            requestAuthorizedLocation()
        }

        findViewById<Button>(R.id.linkButton).setOnClickListener {
            if (!consentCheckBox.isChecked) {
                Toast.makeText(this, R.string.consent_required, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            claimInvite(inviteCodeInput.text.toString())
        }
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    override fun onStop() {
        unregisterReceiver(batteryReceiver)
        super.onStop()
    }

    private fun requestAuthorizedLocation() {
        val fineGranted = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarseGranted = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                LOCATION_PERMISSION_REQUEST
            )
            return
        }

        if (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) &&
            !locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        ) {
            Toast.makeText(this, R.string.enable_location, Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            return
        }

        val provider = if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            LocationManager.GPS_PROVIDER
        } else {
            LocationManager.NETWORK_PROVIDER
        }

        locationValue.setText(R.string.location_loading)
        locationManager.getCurrentLocation(
            provider,
            CancellationSignal(),
            mainExecutor,
            ::showLocation
        )
    }

    private fun showLocation(location: Location?) {
        locationValue.text = if (location == null) {
            getString(R.string.location_unavailable)
        } else {
            getString(R.string.location_value, location.latitude, location.longitude)
        }
        if (location != null && consentCheckBox.isChecked) uploadLocation(location)
    }

    private fun claimInvite(rawCode: String) {
        val inviteCode = rawCode.trim()
        if (inviteCode.length < 20) {
            inviteCodeInput.error = getString(R.string.invalid_invite)
            return
        }

        linkStatus.setText(R.string.linking_device)
        ensureAnonymousAuthentication()
            .continueWithTask {
                val deviceAuthUid = auth.currentUser?.uid
                    ?: throw IllegalStateException("Autenticação não disponível.")
                val inviteId = sha256(inviteCode)
                val inviteRef = firestore.collection("deviceInvites").document(inviteId)

                firestore.runTransaction { transaction ->
                    val inviteSnapshot = transaction.get(inviteRef)
                    val responsibleUid = inviteSnapshot.getString("responsibleUid")
                        ?: throw IllegalStateException("Convite inválido.")
                    val deviceName = inviteSnapshot.getString("deviceName")
                        ?: throw IllegalStateException("Convite inválido.")
                    val expiresAt = inviteSnapshot.getTimestamp("expiresAt")
                        ?: throw IllegalStateException("Convite inválido.")
                    if (inviteSnapshot.getBoolean("claimed") == true ||
                        expiresAt.toDate().time <= System.currentTimeMillis()
                    ) {
                        throw IllegalStateException("Convite expirado.")
                    }

                    val deviceRef = firestore.collection("users").document(responsibleUid)
                        .collection("devices").document(deviceAuthUid)
                    transaction.set(
                        deviceRef,
                        mapOf(
                            "name" to deviceName,
                            "deviceAuthUid" to deviceAuthUid,
                            "inviteId" to inviteId,
                            "online" to true,
                            "battery" to 0,
                            "locationLabel" to "Ainda não informada",
                            "usageMinutes" to 0,
                            "alerts" to 0,
                            "linkedAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        ),
                        SetOptions.merge()
                    )
                    transaction.update(
                        inviteRef,
                        mapOf(
                            "claimed" to true,
                            "claimedBy" to deviceAuthUid,
                            "claimedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    mapOf("responsibleUid" to responsibleUid, "deviceId" to deviceAuthUid)
                }
            }
            .addOnSuccessListener { result ->
                val responsibleUid = result["responsibleUid"] as? String
                val deviceId = result["deviceId"] as? String
                if (responsibleUid.isNullOrBlank() || deviceId.isNullOrBlank()) {
                    showLinkFailure()
                    return@addOnSuccessListener
                }
                preferences.edit()
                    .putString(KEY_RESPONSIBLE_UID, responsibleUid)
                    .putString(KEY_DEVICE_ID, deviceId)
                    .apply()
                inviteCodeInput.text.clear()
                showSavedLink()
            }
            .addOnFailureListener { showLinkFailure() }
    }

    private fun ensureAnonymousAuthentication() =
        auth.currentUser?.let { com.google.android.gms.tasks.Tasks.forResult(it) }
            ?: auth.signInAnonymously()

    private fun sha256(value: String): String = MessageDigest
        .getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }

    private fun showSavedLink() {
        val linked = preferences.contains(KEY_RESPONSIBLE_UID) &&
            preferences.contains(KEY_DEVICE_ID)
        linkStatus.setText(if (linked) R.string.linked_device else R.string.not_linked)
        inviteCodeInput.isEnabled = !linked
        findViewById<Button>(R.id.linkButton).isEnabled = !linked
    }

    private fun showLinkFailure() {
        linkStatus.setText(R.string.link_failed)
    }

    private fun deviceDocument() = preferences.getString(KEY_RESPONSIBLE_UID, null)?.let { userId ->
        preferences.getString(KEY_DEVICE_ID, null)?.let { deviceId ->
            firestore.collection("users").document(userId)
                .collection("devices").document(deviceId)
        }
    }

    private fun uploadDeviceStatus(battery: Int) {
        deviceDocument()?.update(
            mapOf(
                "battery" to battery.coerceIn(0, 100),
                "online" to true,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    private fun uploadLocation(location: Location) {
        val device = deviceDocument() ?: return
        val coordinates = "%.5f, %.5f".format(location.latitude, location.longitude)
        device.update(
            mapOf(
                "locationLabel" to coordinates,
                "online" to true,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        device.collection("locations").add(
            mapOf(
                "latitude" to location.latitude,
                "longitude" to location.longitude,
                "capturedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != LOCATION_PERMISSION_REQUEST) return

        if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
            requestAuthorizedLocation()
        } else {
            locationValue.setText(R.string.location_permission_denied)
        }
    }

    companion object {
        private const val LOCATION_PERMISSION_REQUEST = 100
        private const val KEY_RESPONSIBLE_UID = "responsible_uid"
        private const val KEY_DEVICE_ID = "device_id"
    }
}
