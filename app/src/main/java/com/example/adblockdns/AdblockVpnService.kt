package com.example.adblockdns

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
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
        // Start as a foreground service
        startForeground(1, buildNotification())

        val builder = Builder()
        builder.setSession("AdBlockDNS")
            .addAddress("10.0.0.2", 32)
            .addDnsServer("1.1.1.1")

        vpnInterface = builder.establish()

        scope.launch {
            val input = FileInputStream(vpnInterface!!.fileDescriptor)
            val output = FileOutputStream(vpnInterface!!.fileDescriptor)

            val socket = DatagramSocket()
            val buffer = ByteArray(4096)

            while (isActive) {
                try {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)

                    val dnsQuery = DnsMessage(packet.data)
                    val question: Question = dnsQuery.questions[0]
                    val domain = question.name.toString(true)

                    if (blocklist.contains(domain)) {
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
                    e.printStackTrace()
                }
            }
        }
        return START_STICKY
    }

    private fun buildNotification(): Notification {
        val channelId = "AdBlockDNS_Channel"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "AdBlockDNS",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }

        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("AdBlockDNS")
            .setContentText("Blocking ads with VPN")
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .build()
    }
}
