package com.example.adblockdns

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import kotlinx.coroutines.*
import org.minidns.dnsmessage.DnsMessage
import org.minidns.dnsmessage.Question
import org.minidns.hla.ResolverApi
import org.minidns.record.A
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class AdBlockVpnService : VpnService() {
    private var vpnInterface: ParcelFileDescriptor? = null
    private val scope = CoroutineScope(Dispatchers.IO)

    private val blocklist = setOf(
        "googleads.g.doubleclick.net",
        "pagead2.googlesyndication.com",
        "s.youtube.com",
        "spclient.wg.spotify.com",
        "ads.yahoo.com",
        "adservice.google.com"
    )

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val builder = Builder()
        builder.setSession("AdBlockDNS")
            .addAddress("10.0.0.2", 32)  // dummy VPN IP
            .addDnsServer("1.1.1.1")     // fallback DNS

        vpnInterface = builder.establish()

        scope.launch {
            val socket = DatagramSocket()
            val buffer = ByteArray(4096)

            while (isActive) {
                try {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)

                    val dnsQuery = DnsMessage(packet.data, 0, packet.length)
                    val question: Question = dnsQuery.questions[0]
                    val domain = question.name.toString(true)

                    if (blocklist.contains(domain)) {
                        Log.d("AdBlockDNS", "❌ Blocked: $domain -> 0.0.0.0")

                        val response = dnsQuery.asBuilder()
                            .setQrFlag(true)
                            .addAnswer(A(question.name, 0, InetAddress.getByName("0.0.0.0")))
                            .build()

                        val responseData = response.toArray()
                        val respPacket = DatagramPacket(
                            responseData, responseData.size,
                            packet.address, packet.port
                        )
                        socket.send(respPacket)
                    } else {
                        Log.d("AdBlockDNS", "✅ Allowed: $domain")
                        val result = ResolverApi.INSTANCE.resolve(domain, A::class.java)
                        result?.firstResult?.let { inet ->
                            val response = dnsQuery.asBuilder()
                                .setQrFlag(true)
                                .addAnswer(A(question.name, 60, inet.inetAddress))
                                .build()

                            val responseData = response.toArray()
                            val respPacket = DatagramPacket(
                                responseData, responseData.size,
                                packet.address, packet.port
                            )
                            socket.send(respPacket)
                        }
                    }
                } catch (e: Exception) {
                    Log.e("AdBlockDNS", "Error in VPN loop", e)
                }
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        vpnInterface?.close()
        super.onDestroy()
    }
}
