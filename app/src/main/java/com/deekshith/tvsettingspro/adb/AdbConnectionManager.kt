package com.deekshith.tvsettingspro.adb

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.deekshith.tvsettingspro.util.SettingsEngine
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.util.concurrent.CopyOnWriteArraySet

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

    fun connect(approvalTimeoutMs:Long=60_000){
        val gen=synchronized(lock){
            if(state==State.CONNECTING||state==State.AUTH_PENDING||(state==State.CONNECTED&&conn?.isConnected==true))return
            conn?.close();conn=null;shell=null
            publish(State.CONNECTING,"Connecting to adbd at 127.0.0.1:5555…")
            ++generation
        }
        Thread({run(gen,approvalTimeoutMs)},"adb-connect").apply{isDaemon=true}.start()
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
        if(adbOff()){
            if(!SettingsEngine.canWriteSecure(app))return fail(gen,HELP)
            if (!SettingsEngine.put(app,SettingsEngine.Table.GLOBAL,"adb_enabled","1")) {
                return fail(gen,"ADB debugging appears disabled, but the app could not enable it. Enable ADB debugging manually in Fire TV Developer Options, then retry.")
            }
            Thread.sleep(2_000)
        }
        var error:Exception?=null
        for(attempt in 0..3){
            val c=AdbConnection()
            if(!synchronized(lock){if(gen==generation){conn=c;true}else false})return
            try{
                if(!c.connect(app.filesDir,approvalTimeoutMs){synchronized(lock){if(gen==generation)publish(State.AUTH_PENDING,APPROVE)}}){c.close();return fail(gen,"TV rejected the key. Retry, tick \"Always allow from this computer\", then press OK.")}
                return ready(gen,c)
            }catch(e:Exception){
                c.close();error=e
                if(e is SocketTimeoutException&&state==State.AUTH_PENDING)return fail(gen,"Approval not received. Retry and accept the dialog with \"Always allow\" ticked.")
                if(synchronized(lock){gen!=generation})return
                if(attempt<3)Thread.sleep(1_000L shl attempt)
            }
        }
        fail(gen,if(error is ConnectException)HELP else "Connection error: ${error?.message}")
    }

    private fun ready(gen:Int,c:AdbConnection){
        val sh=AdbShell(c)
        c.onDisconnect={dropped(gen)}
        val id=sh.whoami()
        if(!id.contains("uid=")){c.close();return fail(gen,"adbd accepted the connection but the shell failed: $id")}
        CapabilityRegistry.provision(sh,app.packageName)
        synchronized(lock){
            if(gen!=generation||!c.isConnected){c.close();return}
            shell=sh
            publish(State.CONNECTED,"Connected: $id")
        }
    }

    private fun dropped(gen:Int){
        synchronized(lock){
            if(gen!=generation||state!=State.CONNECTED)return
            shell=null;conn=null
            val now=System.currentTimeMillis()
            drops=if(now-lastDrop>60_000)1 else drops+1
            lastDrop=now
            publish(State.DISCONNECTED,"Connection lost")
        }
        if(drops<=3)main.postDelayed({if(state==State.DISCONNECTED&&gen==generation)connect()},3_000)
    }

    private fun fail(gen:Int,msg:String){
        synchronized(lock){
            if(gen!=generation)return
            conn?.close();conn=null;shell=null
            publish(State.ERROR,msg)
        }
    }

    private fun publish(s:State,d:String){
        state=s;detail=d
        main.post{listeners.forEach{it.onStateChanged(s,d)}}
    }

    private companion object{
        const val HELP="Port 5555 is not reachable.\nOn the TV: Settings → My Fire TV → Developer Options → ADB Debugging → OFF, then ON.\nIf Developer Options is hidden: My Fire TV → About → press OK on the device name 7 times."
        const val APPROVE="Look for \"Allow USB debugging?\" on the TV.\nTick \"Always allow from this computer\", then press OK.\nThis is needed only once."
    }
}
