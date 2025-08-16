package com.example.storytime

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.MenuItem
import android.view.View
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.GravityCompat
import androidx.lifecycle.lifecycleScope
import com.example.storytime.databinding.ActivityMainBinding
import com.google.android.material.navigation.NavigationView
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.*
import kotlin.math.max

@SuppressLint("MissingPermission")
class MainActivity : AppCompatActivity(), NavigationView.OnNavigationItemSelectedListener {

    private lateinit var binding: ActivityMainBinding
    private val serviceUuid: UUID = UUID.fromString("3a7f7e46-5c8b-4a5b-b9b5-9c0b0b5f1c01")

    private val bluetoothAdapter: BluetoothAdapter? by lazy { BluetoothAdapter.getDefaultAdapter() }
    private var bluetoothSocket: BluetoothSocket? = null
    private var outWriter: OutputStreamWriter? = null
    private var inReader: BufferedReader? = null

    private var connectionJob: Job? = null
    private var pingJob: Job? = null

    private var bytesSent: Long = 0
    private var bytesReceived: Long = 0

    private var currentStories: List<StoryMeta> = emptyList()
    private var currentStory: Story? = null
    private lateinit var storyListAdapter: StoryListAdapter

    private var isDataBlocked = false
    private var tempPasswordForLogin: String? = null

    private enum class ConnectionState { DISCONNECTED, CONNECTING, CONNECTED }

    private val composeLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val json = res.data?.getStringExtra("story_json") ?: return@registerForActivityResult
            sendLine("SUBMIT_STORY $json")
            toast("Submitting story…")
        }
    }

    private val loginLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val command = res.data?.getStringExtra("command")
            val username = res.data?.getStringExtra("username")
            val password = res.data?.getStringExtra("password")

            if (command?.startsWith("LOGIN") == true) {
                tempPasswordForLogin = password
            }
            AppPreferences.username = username
            command?.let { sendLine(it) }
        }
    }

    private val enableBluetoothLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            toast("Bluetooth is required to use this app.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.appBarMain.toolbar)
        val toggle = ActionBarDrawerToggle(
            this, binding.drawerLayout, binding.appBarMain.toolbar,
            R.string.navigation_drawer_open, R.string.navigation_drawer_close
        )
        binding.drawerLayout.addDrawerListener(toggle)
        toggle.syncState()
        binding.navView.setNavigationItemSelectedListener(this)

        storyListAdapter = StoryListAdapter(this, mutableListOf())
        binding.appBarMain.contentMain.listView.adapter = storyListAdapter

        updateUiForState(ConnectionState.DISCONNECTED)
        setupClickListeners()

        if (bluetoothAdapter == null) {
            toast("This device does not support Bluetooth")
            binding.appBarMain.contentMain.connectBtn.isEnabled = false
            return
        }
        requestBtPermissions()
        refreshPairedDevices()
        updateNavHeader()
        checkDataLimitState()
    }

    override fun onResume() {
        super.onResume()
        storyListAdapter.notifyDataSetChanged()
    }

    private fun updateUiForState(state: ConnectionState) {
        val content = binding.appBarMain.contentMain
        when (state) {
            ConnectionState.DISCONNECTED -> {
                content.statusText.text = "Select a device and connect"
                content.disconnectedLayout.visibility = View.VISIBLE
                content.disconnectedLayout.isEnabled = true
                content.connectedLayout.visibility = View.GONE
                content.signalText.visibility = View.GONE
                content.dataUsageText.visibility = View.GONE
            }
            ConnectionState.CONNECTING -> {
                content.statusText.text = "Connecting..."
                content.disconnectedLayout.isEnabled = false
                content.connectedLayout.visibility = View.GONE
                content.signalText.visibility = View.GONE
                content.dataUsageText.visibility = View.GONE
            }
            ConnectionState.CONNECTED -> {
                content.statusText.text = "Connected"
                content.disconnectedLayout.visibility = View.GONE
                content.connectedLayout.visibility = View.VISIBLE
                content.signalText.visibility = View.VISIBLE
                content.dataUsageText.visibility = View.VISIBLE
            }
        }
    }

    private fun checkDataLimitState() {
        if (AppPreferences.isDataBlocked) {
            val blockStartTime = AppPreferences.blockStartTime
            val currentTime = System.currentTimeMillis()
            val elapsedSeconds = (currentTime - blockStartTime) / 1000
            val cooldownSeconds = 180

            if (elapsedSeconds < cooldownSeconds) {
                val remainingSeconds = cooldownSeconds - elapsedSeconds
                isDataBlocked = true
                showDataLimitDialog(remainingSeconds)
            } else {
                AppPreferences.clearBlock()
                isDataBlocked = false
            }
        }
    }

    private fun setupClickListeners() {
        val content = binding.appBarMain.contentMain
        content.connectBtn.setOnClickListener {
            val device = selectedDevice() ?: run { toast("Pick a paired device"); return@setOnClickListener }
            connectToDevice(device)
        }
        content.disconnectBtn.setOnClickListener { disconnect() }
        content.loadStoriesBtn.setOnClickListener { sendLine("GET_STORIES") }
        content.createStoryBtn.setOnClickListener {
            if (AppPreferences.username == null) {
                toast("Please log in to create a story.")
                return@setOnClickListener
            }
            composeLauncher.launch(Intent(this, ComposeActivity::class.java))
        }
        content.listView.setOnItemClickListener { _, _, position, _ ->
            if (currentStory == null) {
                val storyMeta = storyListAdapter.getItem(position)
                storyMeta?.let { sendLine("GET_STORY ${it.id}") }
            } else {
                val ch = currentStory!!.chapters[position]
                content.chapterTitle.text = "Chapter ${ch.number}: ${ch.title}"
                content.storyText.text = ch.text
                content.chapterTitle.visibility = View.VISIBLE
                content.storyText.visibility = View.VISIBLE
            }
        }
        content.backToStoriesBtn.setOnClickListener {
            showStoryListView()
        }
    }

    private fun connectToDevice(device: BluetoothDevice) {
        if (bluetoothAdapter?.isEnabled == false) {
            enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return
        }
        connectionJob?.cancel()
        connectionJob = lifecycleScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { updateUiForState(ConnectionState.CONNECTING) }
            try {
                bluetoothAdapter?.cancelDiscovery()
                val socket = device.createRfcommSocketToServiceRecord(serviceUuid)
                socket.connect()
                bytesSent = 0
                bytesReceived = 0
                bluetoothSocket = socket
                outWriter = OutputStreamWriter(socket.outputStream, Charsets.UTF_8)
                inReader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
                withContext(Dispatchers.Main) {
                    updateByteCounterUi()
                    updateUiForState(ConnectionState.CONNECTED)
                    checkDataLimitState()
                }
                sendLine("HELLO ${clientId()}")

                val user = AppPreferences.username
                val pass = AppPreferences.password
                if (!user.isNullOrEmpty() && !pass.isNullOrEmpty()){
                    sendLine("LOGIN $user $pass")
                }

                startSignalPings()
                startReaderLoop()
            } catch (e: IOException) {
                withContext(Dispatchers.Main) { toast("Connection failed: ${e.message}") }
                disconnect()
            }
        }
    }

    private fun disconnect() {
        connectionJob?.cancel()
        pingJob?.cancel()
        try { bluetoothSocket?.close() } catch (_: IOException) {}
        outWriter = null
        inReader = null
        binding.root.post {
            updateUiForState(ConnectionState.DISCONNECTED)
            bytesSent = 0
            bytesReceived = 0
            updateByteCounterUi()
        }
    }

    private suspend fun startReaderLoop() = withContext(Dispatchers.IO) {
        while (isActive && bluetoothSocket?.isConnected == true) {
            try {
                val line = inReader?.readLine() ?: break
                bytesReceived += line.toByteArray(Charsets.UTF_8).size + 1L
                withContext(Dispatchers.Main) { updateByteCounterUi() }
                handleServerLine(line)
            } catch (e: IOException) {
                break
            }
        }
        withContext(Dispatchers.Main) { disconnect() }
    }

    private fun handleServerLine(line: String) = lifecycleScope.launch(Dispatchers.Main) {
        Log.d("SERVER_RESPONSE", "Received: '$line'")
        val content = binding.appBarMain.contentMain
        try {
            when {
                line.startsWith("OK HELLO") -> content.statusText.text = "Connected"
                line.startsWith("ERROR") -> toast(line.substring(6))
                line.startsWith("STORIES") -> parseStoriesList(line.substring(8))
                line.startsWith("STORY") -> parseSingleStory(line.substring(6))
                line.startsWith("OK_REGISTER") -> toast("Registration successful! Please log in.")
                line.startsWith("OK_LOGIN") -> {
                    val status = line.substringAfter("OK_LOGIN ").trim()
                    AppPreferences.isProUser = (status == "PRO")
                    if (tempPasswordForLogin != null) {
                        AppPreferences.password = tempPasswordForLogin
                        tempPasswordForLogin = null
                    }
                    updateNavHeader()
                    toast("Logged in!")
                    binding.navView.menu.findItem(R.id.nav_login).isVisible = false
                    binding.navView.menu.findItem(R.id.nav_logout).isVisible = true
                    sendLine("GET_STORIES")
                }
                line.startsWith("DATA_LIMIT_EXCEEDED") -> {
                    pingJob?.cancel() // *** FIX: Stop pings when blocked
                    isDataBlocked = true
                    AppPreferences.isDataBlocked = true
                    AppPreferences.blockStartTime = System.currentTimeMillis()
                    val cooldown = line.substringAfter(" ").toLongOrNull() ?: 180L
                    showDataLimitDialog(cooldown)
                }
                line.startsWith("DATA_UNBLOCKED") -> {
                    isDataBlocked = false
                    AppPreferences.clearBlock()
                    dismissDataLimitDialog()
                    startSignalPings() // *** FIX: Restart pings when unblocked
                    toast("Data limit has been reset!")
                }
                line.startsWith("PRO_REQUEST_APPROVED") -> {
                    AppPreferences.isProUser = true
                    updateNavHeader()
                    toast("Congrats! You are now a Pro user.")
                    if(isDataBlocked){
                        isDataBlocked = false
                        AppPreferences.clearBlock()
                        dismissDataLimitDialog()
                        startSignalPings() // *** FIX: Restart pings when unblocked by getting Pro
                    }
                }
                line.startsWith("PRO_REQUEST_DENIED") -> toast("Your Pro request was denied.")
                line.startsWith("PONG") -> handlePong(line)
                else -> Log.w("SERVER_RESPONSE", "Unhandled command: $line")
            }
        } catch (e: JSONException) {
            Log.e("SERVER_RESPONSE", "JSON parsing failed for line: '$line'", e)
            toast("Error parsing server data.")
        }
    }

    private fun sendLine(s: String) {
        val command = s.split(" ")[0].uppercase()

        // *** FIX: PING is no longer considered essential for bypassing the data block
        val isEssentialCommand = when (command) {
            "HELLO", "LOGIN", "REGISTER", "REQUEST_PRO" -> true
            else -> false
        }

        if (isDataBlocked && !isEssentialCommand) {
            toast("Data is blocked due to limit. Wait for cooldown.")
            return
        }

        if (bluetoothSocket?.isConnected != true) {
            if (command != "LOGIN" && command != "REGISTER") {
                toast("Not connected to server.")
                return
            }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val lineToSend = "$s\n"
                outWriter?.apply { write(lineToSend); flush() }
                bytesSent += lineToSend.toByteArray(Charsets.UTF_8).size
                withContext(Dispatchers.Main) { updateByteCounterUi() }
            } catch (e: IOException) {
                withContext(Dispatchers.Main) { disconnect() }
            }
        }
    }

    private fun showDataLimitDialog(seconds: Long) {
        val dialog = DataLimitDialogFragment.newInstance(seconds)
        dialog.onRequestProListener = {
            if (bluetoothSocket?.isConnected == true) {
                sendLine("REQUEST_PRO")
            } else {
                dismissDataLimitDialog()
                toast("Please connect to a server to send the request.")
            }
        }
        dialog.show(supportFragmentManager, "DataLimitDialog")
    }

    private fun dismissDataLimitDialog() {
        val dialog = supportFragmentManager.findFragmentByTag("DataLimitDialog") as? DataLimitDialogFragment
        dialog?.dismiss()
    }

    override fun onNavigationItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.nav_login -> {
                if (bluetoothSocket?.isConnected == true) {
                    loginLauncher.launch(Intent(this, LoginActivity::class.java))
                } else {
                    toast("Connect to a server first.")
                }
            }
            R.id.nav_logout -> {
                AppPreferences.logout()
                updateNavHeader()
                item.isVisible = false
                binding.navView.menu.findItem(R.id.nav_login).isVisible = true
                toast("Logged out.")
            }
            R.id.nav_go_pro -> {
                if (AppPreferences.username == null) {
                    toast("Please log in first.")
                } else if (AppPreferences.isProUser) {
                    toast("You are already a Pro user!")
                } else {
                    sendLine("REQUEST_PRO")
                    toast("Pro request sent to server.")
                }
            }
            R.id.nav_settings -> {
                startActivity(Intent(this, SettingsActivity::class.java))
            }
        }
        binding.drawerLayout.closeDrawer(GravityCompat.START)
        return true
    }

    private fun updateNavHeader() {
        val headerView = binding.navView.getHeaderView(0)
        val usernameTv = headerView.findViewById<TextView>(R.id.nav_header_username)
        val statusTv = headerView.findViewById<TextView>(R.id.nav_header_status)

        if (AppPreferences.username != null) {
            usernameTv.text = AppPreferences.username
            statusTv.text = if (AppPreferences.isProUser) "Pro Member" else "Free Member"
            binding.navView.menu.findItem(R.id.nav_login).isVisible = false
            binding.navView.menu.findItem(R.id.nav_logout).isVisible = true
        } else {
            usernameTv.text = "Not Logged In"
            statusTv.text = "Connect and log in"
            binding.navView.menu.findItem(R.id.nav_login).isVisible = true
            binding.navView.menu.findItem(R.id.nav_logout).isVisible = false
        }
    }

    private fun updateByteCounterUi() {
        val content = binding.appBarMain.contentMain
        val sentStr = formatBytes(bytesSent)
        val receivedStr = formatBytes(bytesReceived)
        content.dataUsageText.text = "Data: $sentStr sent / $receivedStr received"
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return "%.2f KB".format(kb)
        val mb = kb / 1024.0
        return "%.2f MB".format(mb)
    }

    private fun hasPermission(permission: String): Boolean {
        return ActivityCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestBtPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!hasPermission(Manifest.permission.BLUETOOTH_CONNECT) || !hasPermission(Manifest.permission.BLUETOOTH_SCAN)) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN), 42)
            }
        } else {
            if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 42)
            }
        }
    }

    private fun refreshPairedDevices() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) return
        val content = binding.appBarMain.contentMain
        val bonded = bluetoothAdapter?.bondedDevices?.toList() ?: emptyList()
        val names = bonded.map { "${it.name ?: "Unknown"} (${it.address})" }
        content.deviceSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
    }

    private fun selectedDevice(): BluetoothDevice? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) return null
        val content = binding.appBarMain.contentMain
        val idx = content.deviceSpinner.selectedItemPosition
        val bonded = bluetoothAdapter?.bondedDevices?.toList() ?: return null
        return if (idx in bonded.indices) bonded[idx] else null
    }

    private fun clientId(): String {
        val prefs = getSharedPreferences("storytime", MODE_PRIVATE)
        return prefs.getString("client_id", null) ?: ("android-" + UUID.randomUUID().toString().take(8)).also {
            prefs.edit().putString("client_id", it).apply()
        }
    }

    private fun startSignalPings() {
        pingJob?.cancel()
        pingJob = lifecycleScope.launch(Dispatchers.IO) {
            while (isActive) {
                // We check isDataBlocked here now, as a secondary safety measure
                if (!isDataBlocked) {
                    sendLine("PING ${SystemClock.elapsedRealtime()}")
                }
                delay(3000)
            }
        }
    }

    private fun handlePong(line: String) {
        val content = binding.appBarMain.contentMain
        val ts = line.substringAfter("PONG ").toLongOrNull() ?: return
        val rtt = max(1L, SystemClock.elapsedRealtime() - ts)
        val bars = when { rtt <= 80 -> 4; rtt <= 150 -> 3; rtt <= 300 -> 2; rtt <= 600 -> 1; else -> 0 }
        val barStr = buildString { repeat(bars) { append('█') }; repeat(4 - bars) { append('░') } }
        content.signalText.text = "Signal: $barStr  ms: $rtt"
    }

    private fun parseStoriesList(json: String) {
        val arr = JSONArray(json)
        currentStories = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            StoryMeta(o.getString("id"), o.getString("title"), o.getString("author"), o.getInt("chapters"), o.getString("coverImageB64"))
        }
        showStoryListView()
    }

    private fun parseSingleStory(json: String) {
        val content = binding.appBarMain.contentMain
        val o = JSONObject(json)
        val chapArr = o.getJSONArray("chapters")
        val chaps = (0 until chapArr.length()).map { i ->
            val c = chapArr.getJSONObject(i)
            Chapter(c.getInt("number"), c.getString("title"), c.getString("text"))
        }
        currentStory = Story(o.getString("id"), o.getString("title"), o.getString("author"), o.getString("coverImageB64"), chaps)
        content.sectionTitle.text = "Chapters — ${currentStory!!.title}"
        content.chapterTitle.text = ""
        content.storyText.text = ""
        content.backToStoriesBtn.visibility = View.VISIBLE
        content.listView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, chaps.map { "Chapter ${it.number}: ${it.title}" })

        content.chapterTitle.visibility = View.INVISIBLE
        content.storyText.visibility = View.INVISIBLE
    }

    private fun showStoryListView() {
        val content = binding.appBarMain.contentMain
        currentStory = null
        content.chapterTitle.text = ""
        content.storyText.text = ""
        content.sectionTitle.text = "Stories"
        content.backToStoriesBtn.visibility = View.GONE
        content.listView.adapter = storyListAdapter
        storyListAdapter.clear()
        storyListAdapter.addAll(currentStories)
    }

    private fun toast(s: String) {
        runOnUiThread {
            Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        disconnect()
    }

    override fun onBackPressed() {
        if (binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
        } else if (currentStory != null) {
            showStoryListView()
        }
        else {
            super.onBackPressed()
        }
    }
}