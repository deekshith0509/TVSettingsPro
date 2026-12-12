package com.deekshith.tvsettingspro.adb

import android.util.Log
import java.io.*
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "AdbConnection"

class AdbConnection(private val host:String="127.0.0.1",private val port:Int=5555):Closeable{
    private class Stream{
        @Volatile var remoteId=0
        val buf=ByteArrayOutputStream()
        val done=CountDownLatch(1)
        @Volatile var broken=false
        @Volatile var truncated=false
    }
    private val socket=Socket()
    private lateinit var inp:DataInputStream
    private lateinit var out:OutputStream
    private val nextId=AtomicInteger(1)
    private val streams=ConcurrentHashMap<Int,Stream>()
    @Volatile private var alive=false
    private val disconnected=java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile var onDisconnect:(()->Unit)?=null
    val isConnected get()=alive&&!socket.isClosed

    fun connect(filesDir:File,approvalTimeoutMs:Long=60_000,onAuthPending:()->Unit={}):Boolean{
        val keys=AdbCrypto.loadOrGenerate(filesDir)
        Log.d(TAG,"connect() socket.connect to $host:$port")
        socket.connect(InetSocketAddress(host,port),3_000)
        Log.d(TAG,"connect() socket connected")
        socket.soTimeout=10_000
        socket.tcpNoDelay=true
        inp=DataInputStream(BufferedInputStream(socket.getInputStream()))
        out=socket.getOutputStream()
        send(AdbProtocol.makeCnxn())
        Log.d(TAG,"connect() CNXN sent")
        var signed=false
        var offered=false
        while(true){
            val m=AdbProtocol.readMessage(inp)
            Log.d(TAG,"connect() read message cmd=0x${"%08X".format(m.command)} arg0=${m.arg0}")
            when(m.command){
                AdbProtocol.CMD_AUTH->if(m.arg0==AdbProtocol.AUTH_TOKEN)when{
                    !signed->{
                        Log.d(TAG,"connect() AUTH_TOKEN, sending AUTH_SIGNATURE")
                        signed=true
                        send(AdbProtocol.makeAuthSig(AdbCrypto.signToken(m.data,keys.privateKey)))
                    }
                    !offered->{
                        Log.d(TAG,"connect() AUTH_TOKEN again, sending AUTH_RSAPUBKEY + onAuthPending()")
                        offered=true
                        socket.soTimeout=approvalTimeoutMs.toInt()
                        send(AdbProtocol.makeAuthPub(AdbCrypto.encodePublicKey(keys.publicKey)))
                        onAuthPending()
                    }
                    else->{
                        Log.d(TAG,"connect() AUTH_TOKEN rejected, returning false")
                        return false
                    }
                }
                AdbProtocol.CMD_CNXN->{
                    Log.d(TAG,"connect() CMD_CNXN received, connected!")
                    socket.soTimeout=0
                    socket.keepAlive=true
                    startReadLoop()
                    return true
                }
                AdbProtocol.CMD_STLS->throw IOException("Port $port requires TLS pairing, which this app does not support")
                else->Log.d(TAG,"connect() unexpected command 0x${"%08X".format(m.command)}")
            }
        }
    }

    private fun send(m:AdbProtocol.Message)=synchronized(this){AdbProtocol.writeMessage(out,m)}

    fun exec(cmd:String,timeoutMs:Long=15_000):String{
        if(!isConnected){Log.d(TAG,"exec($cmd) not connected");return "Error: ADB disconnected"}
        Log.d(TAG,"exec($cmd)")
        val id=nextId.getAndIncrement()
        val s=Stream()
        streams[id]=s
        return try{
            send(AdbProtocol.makeOpen(id,"shell:$cmd"))
            val finished=s.done.await(timeoutMs,TimeUnit.MILLISECONDS)
            if(!finished&&s.remoteId!=0)runCatching{send(AdbProtocol.makeClose(id,s.remoteId))}
            val text=synchronized(s.buf){s.buf.toString("UTF-8")}.trimEnd()
            when{s.broken->"Error: ADB connection lost\n$text".trimEnd();!finished->"Error: timed out\n$text".trimEnd();s.truncated->"Error: OUTPUT_LIMIT\n$text".trimEnd();else->text}
        }catch(e:Exception){
            Log.d(TAG,"exec($cmd) exception: ${e::class.simpleName} ${e.message}")
            closeAndNotify("exec-exception");"Error: ${e.message}"
        }
        finally{streams.remove(id)}
    }

    private fun startReadLoop(){
        alive=true
        Thread({
            var reason="unknown"
            try{while(alive)dispatch(AdbProtocol.readMessage(inp));reason="closed"}
            catch(e:java.io.EOFException){reason="EOF"}
            catch(e:java.net.SocketException){reason=if(alive)"socket-reset: ${e.message}" else "cancelled"}
            catch(e:java.io.IOException){reason="io: ${e.message}"}
            catch(e:Exception){reason="protocol: ${e::class.simpleName} ${e.message}"}
            val unexpected=alive
            Log.d(TAG,"readLoop exited reason=$reason unexpected=$unexpected")
            if(unexpected) closeAndNotify("readLoop:$reason") else close()
        },"adb-read").apply{isDaemon=true}.start()
    }

    private fun closeAndNotify(reason:String){
        if(disconnected.compareAndSet(false,true)){
            Log.d(TAG,"closeAndNotify reason=$reason")
            close()
            onDisconnect?.invoke()
        }
    }

    private fun dispatch(m:AdbProtocol.Message){
        val s=streams[m.arg1]
        when(m.command){
            AdbProtocol.CMD_OKAY->s?.remoteId=m.arg0
            AdbProtocol.CMD_WRTE->if(s!=null){synchronized(s.buf){if(s.buf.size()<4_000_000)s.buf.write(m.data) else if(!s.truncated){s.truncated=true;Log.w(TAG,"stream ${m.arg1} output truncated at 4MB")}};send(AdbProtocol.makeOkay(m.arg1,m.arg0))}else send(AdbProtocol.makeClose(m.arg1,m.arg0))
            AdbProtocol.CMD_CLSE->if(s!=null){if(m.arg0!=0)send(AdbProtocol.makeClose(m.arg1,m.arg0));s.done.countDown()}
        }
    }

    override fun close(){
        Log.d(TAG,"close()")
        alive=false
        runCatching{socket.close()}
        streams.values.forEach{it.broken=true;it.done.countDown()}
    }
}
