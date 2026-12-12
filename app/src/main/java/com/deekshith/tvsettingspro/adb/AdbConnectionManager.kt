package com.deekshith.tvsettingspro.adb

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import com.deekshith.tvsettingspro.util.SettingsEngine
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.util.concurrent.CopyOnWriteArraySet

private const val TAG = "AdbConnMgr"

class AdbConnectionManager(ctx:Context){
    enum class State{DISCONNECTED,CONNECTING,AUTH_PENDING,CONNECTED,ERROR}
    interface Listener{fun onStateChanged(state:State,detail:String)}

    private val app=ctx.applicationContext
    private val main=Handler(Looper.getMainLooper())
    private val listeners=CopyOnWriteArraySet<Listener>()
    private val lock=Any()
    private var generation=0
    private var conn:AdbConnection?=null
    private var drops=0
    private var lastDrop=0L
    @Volatile var state=State.DISCONNECTED;private set
    @Volatile var shell:AdbShell?=null;private set
    @Volatile var detail="";private set

    fun addListener(l:Listener){listeners+=l}
    fun removeListener(l:Listener){listeners-=l}

    fun connect(approvalTimeoutMs: Long = 60_000) {
        require(approvalTimeoutMs in 1_000L..300_000L) {
            "approvalTimeoutMs must be between 1 and 300 seconds"
        }
        val gen = synchronized(lock) {
            if (state == State.CONNECTING || state == State.AUTH_PENDING ||
                (state == State.CONNECTED && conn?.isConnected == true)) {
                Log.d(TAG, "connect() skipped: state=$state")
                return
            }
            val nextGeneration = ++generation
            conn?.close()
            conn = null
            shell = null
            Log.d(TAG, "connect() gen=$nextGeneration state=CONNECTING")
            publish(State.CONNECTING, "Connecting to adbd at 127.0.0.1:5555…")
            nextGeneration
        }
        Thread({ run(gen, approvalTimeoutMs) }, "adb-connect-$gen").apply {
            isDaemon = true
            start()
        }
    }

    fun disconnect(){
        synchronized(lock){
            generation++
            conn?.close();conn=null;shell=null
            publish(State.DISCONNECTED,"Disconnected")
        }
    }

    fun retry(){disconnect();connect()}

    private fun adbOff()=runCatching{Settings.Global.getString(app.contentResolver,"adb_enabled")=="0"}.getOrDefault(false)

    private fun run(gen:Int,approvalTimeoutMs:Long){
        Log.d(TAG,"run() gen=$gen started")
        if(adbOff()){
            Log.d(TAG,"run() gen=$gen adb is OFF, attempting to enable")
            if(!SettingsEngine.canWriteSecure(app)){
                Log.d(TAG,"run() gen=$gen cannot write secure settings")
                return fail(gen,HELP)
            }
            if (!SettingsEngine.put(app,SettingsEngine.Table.GLOBAL,"adb_enabled","1")) {
                Log.d(TAG,"run() gen=$gen failed to enable adb")
                return fail(gen,"ADB debugging appears disabled, but the app could not enable it. Enable ADB debugging manually in Fire TV Developer Options, then retry.")
            }
            Log.d(TAG,"run() gen=$gen adb enabled, waiting 2s")
            Thread.sleep(2_000)
        } else {
            Log.d(TAG,"run() gen=$gen adb already enabled")
        }
        var error:Exception?=null
        for(attempt in 0..3){
            val c=AdbConnection()
            if(!synchronized(lock){if(gen==generation){conn=c;true}else false}){Log.d(TAG,"run() gen=$gen stale, aborting");return}
            try{
                Log.d(TAG,"run() gen=$gen attempt=$attempt calling c.connect()")
                if(!c.connect(app.filesDir,approvalTimeoutMs){synchronized(lock){if(gen==generation)publish(State.AUTH_PENDING,APPROVE)}}){
                    Log.d(TAG,"run() gen=$gen attempt=$attempt c.connect() returned false")
                    c.close();return fail(gen,"TV rejected the key. Retry, tick \"Always allow from this computer\", then press OK.")
                }
                Log.d(TAG,"run() gen=$gen attempt=$attempt c.connect() succeeded")
                return ready(gen,c)
            }catch(e:Exception){
                Log.d(TAG,"run() gen=$gen attempt=$attempt exception: ${e::class.simpleName} ${e.message}")
                c.close();error=e
                if(e is SocketTimeoutException&&state==State.AUTH_PENDING)return fail(gen,"Approval not received. Retry and accept the dialog with \"Always allow\" ticked.")
                if(synchronized(lock){gen!=generation}){Log.d(TAG,"run() gen=$gen stale during catch");return}
                if(attempt<3)Thread.sleep(1_000L shl attempt)
            }
        }
        Log.d(TAG,"run() gen=$gen all attempts failed")
        val msg = if (error is ConnectException) HELP else "Connection error: ${error?.message ?: "unknown"}"
        fail(gen,msg)
    }

    private fun ready(gen:Int,c:AdbConnection){
        Log.d(TAG,"ready() gen=$gen creating AdbShell")
        val sh=AdbShell(c)
        c.onDisconnect={dropped(gen)}
        val id=sh.whoami()
        Log.d(TAG,"ready() gen=$gen whoami=$id")
        if(!id.contains("uid=")){c.close();return fail(gen,"adbd accepted the connection but the shell failed: $id")}
        // Broad privilege grants are opt-in; user triggers them via setup screens — not automatically on connect.
        synchronized(lock){
            if(gen!=generation||!c.isConnected){c.close();return}
            shell=sh
            Log.d(TAG,"ready() gen=$gen publishing CONNECTED")
            publish(State.CONNECTED,"Connected: $id")
        }
    }

    private fun dropped(gen:Int){
        synchronized(lock){
            if(gen!=generation||state!=State.CONNECTED){Log.d(TAG,"dropped() gen=$gen stale");return}
            shell=null;conn=null
            val now=System.currentTimeMillis()
            drops=if(now-lastDrop>60_000)1 else drops+1
            lastDrop=now
            Log.d(TAG,"dropped() gen=$gen drops=$drops")
            publish(State.DISCONNECTED,"Connection lost")
        }
        if(drops<=3)main.postDelayed({if(state==State.DISCONNECTED&&gen==generation)connect()},3_000)
    }

    private fun fail(gen:Int,msg:String){
        synchronized(lock){
            if(gen!=generation){Log.d(TAG,"fail() gen=$gen stale");return}
            Log.d(TAG,"fail() gen=$gen msg=$msg")
            conn?.close();conn=null;shell=null
            publish(State.ERROR,msg)
        }
    }

    private fun publish(s:State,d:String){
        state=s;detail=d
        Log.d(TAG,"publish() state=$s detail=$d")
        main.post{listeners.forEach{it.onStateChanged(s,d)}}
    }

    private companion object{
        const val HELP="Port 5555 is not reachable.\nOn the TV: Settings → My Fire TV → Developer Options → ADB Debugging → OFF, then ON.\nIf Developer Options is hidden: My Fire TV → About → press OK on the device name 7 times."
        const val APPROVE="Look for \"Allow USB debugging?\" on the TV.\nTick \"Always allow from this computer\", then press OK.\nThis is needed only once."
    }
}
