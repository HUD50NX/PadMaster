package com.hudson.fatx

import android.app.Activity
import android.app.PendingIntent
import android.content.*
import android.hardware.usb.*
import android.os.Bundle
import android.view.View
import android.widget.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MainActivity : Activity() {
    private lateinit var usb: UsbManager
    private lateinit var log: TextView
    private var device: UsbDevice? = null
    private val action = "com.hudson.fatx.USB_PERMISSION"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usb = getSystemService(USB_SERVICE) as UsbManager
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 20)
            setBackgroundColor(0xFF10131B.toInt())
        }
        root.addView(TextView(this).apply {
            text = "XBOX FATX EXPLORER"; textSize = 23f
            setTextColor(0xFFB69CFF.toInt())
        })
        root.addView(TextView(this).apply {
            text = "Leitor experimental de HD Xbox 360 via USB OTG"
            textSize = 14f; setTextColor(0xFFB9C0D0.toInt()); setPadding(0, 8, 0, 18)
        })
        root.addView(Button(this).apply {
            text = "PROCURAR HD USB"; setOnClickListener { findDrive() }
        })
        log = TextView(this).apply {
            text = "Conecte o HD pelo adaptador OTG e toque em Procurar.\n\nLeitura somente; nenhuma gravação é feita."
            textSize = 15f; setTextColor(0xFFE5E8F0.toInt()); setPadding(0, 20, 0, 0)
        }
        root.addView(log)
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun say(s: String) { runOnUiThread { log.text = s } }

    private fun findDrive() {
        val candidates = usb.deviceList.values.filter { d ->
            (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE }
        }
        if (candidates.isEmpty()) {
            say("Nenhum dispositivo USB de armazenamento encontrado.\n\nConfira se o celular suporta OTG e se o HD recebe alimentação suficiente. Alguns HDs precisam de fonte ou hub USB alimentado.")
            return
        }
        device = candidates.first()
        val d = device!!
        val pi = PendingIntent.getBroadcast(this, 0, Intent(action).setPackage(packageName), PendingIntent.FLAG_MUTABLE)
        registerReceiver(receiver, IntentFilter(action), RECEIVER_NOT_EXPORTED)
        if (!usb.hasPermission(d)) {
            say("HD detectado: VID %04X / PID %04X\nSolicitando autorização USB…".format(d.vendorId, d.productId))
            usb.requestPermission(d, pi)
        } else inspect(d)
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == action) {
                val d = device ?: return
                if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) inspect(d)
                else say("Permissão USB negada.")
            }
        }
    }

    private fun inspect(d: UsbDevice) {
        try {
            val intf = (0 until d.interfaceCount).map { d.getInterface(it) }
                .first { it.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE }
            val endpoints = (0 until intf.endpointCount).map { intf.getEndpoint(it) }
            val bulkIn = endpoints.first { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK && it.direction == UsbConstants.USB_DIR_IN }
            val bulkOut = endpoints.first { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK && it.direction == UsbConstants.USB_DIR_OUT }
            val conn = usb.openDevice(d) ?: error("Não foi possível abrir o dispositivo.")
            if (!conn.claimInterface(intf, true)) error("Não foi possível acessar a interface USB.")
            val transport = UsbMassStorage(conn, bulkIn, bulkOut)
            val capacity = transport.capacity()
            val sectors = capacity.first
            val sectorSize = capacity.second
            val found = mutableListOf<Long>()
            val known = listOf(0x10C080000L, 0x118EB0000L, 0x120EB0000L, 0x130EB0000L)
            for (offset in known) {
                val lba = offset / sectorSize
                if (lba < sectors) {
                    val b = transport.read(lba, 1, sectorSize)
                    val magic = String(b, 0, 4, Charsets.US_ASCII)
                    if (magic == "XTAF" || magic == "FATX") found.add(offset)
                }
            }
            if (found.isEmpty()) {
                var lba = 0L
                val max = minOf(sectors, (64L * 1024 * 1024) / sectorSize)
                while (lba < max) {
                    val b = transport.read(lba, 1, sectorSize)
                    val magic = String(b, 0, 4, Charsets.US_ASCII)
                    if (magic == "XTAF" || magic == "FATX") found.add(lba * sectorSize)
                    lba += 128
                }
            }
            val result = StringBuilder()
            result.append("Dispositivo USB reconhecido\n")
            result.append("Capacidade: %.1f GB\n".format(sectors.toDouble() * sectorSize / 1e9))
            result.append("Setor: $sectorSize bytes\n\n")
            if (found.isEmpty()) {
                result.append("Nenhuma assinatura FATX encontrada nas posições verificadas.\n")
                result.append("O layout pode ser diferente ou exigir uma varredura mais ampla.")
            } else {
                result.append("Partições FATX/XTAF encontradas:\n")
                found.forEachIndexed { i, off -> result.append("${i + 1}. Offset 0x%X (%d bytes)\n".format(off, off)) }
                result.append("\nEsta compilação valida a conexão e localiza volumes; a navegação/cópia ainda será adicionada.")
            }
            conn.releaseInterface(intf); conn.close()
            say(result.toString())
        } catch (e: Exception) {
            say("Falha ao ler o HD: ${e.message}\n\nVerifique alimentação do disco e compatibilidade do adaptador OTG.")
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        super.onDestroy()
    }
}

private class UsbMassStorage(
    private val conn: UsbDeviceConnection,
    private val input: UsbEndpoint,
    private val output: UsbEndpoint
) {
    private var tag = 1
    fun capacity(): Pair<Long, Int> {
        val cdb = byteArrayOf(0x25,0,0,0,0,0,0,0,0,0)
        val data = command(cdb, 8)
        val last = be32(data, 0)
        val size = be32(data, 4).toInt()
        require(size in 512..4096) { "Tamanho de setor inesperado: $size" }
        return Pair(last + 1, size)
    }
    fun read(lba: Long, count: Int, sectorSize: Int): ByteArray {
        require(lba in 0..0xFFFFFFFFL && count in 1..65535)
        val cdb = ByteArray(10)
        cdb[0] = 0x28
        putBe32(cdb, 2, lba.toInt())
        cdb[7] = (count shr 8).toByte(); cdb[8] = count.toByte()
        return command(cdb, count * sectorSize)
    }
    private fun command(cdb: ByteArray, length: Int): ByteArray {
        val current = tag++
        val cbw = ByteBuffer.allocate(31).order(ByteOrder.LITTLE_ENDIAN)
        cbw.putInt(0x43425355); cbw.putInt(current); cbw.putInt(length)
        cbw.put(0x80.toByte()); cbw.put(0); cbw.put(cdb.size.toByte()); cbw.put(cdb)
        val raw = cbw.array()
        check(conn.bulkTransfer(output, raw, raw.size, 5000) == raw.size) { "Falha enviando comando USB." }
        val data = ByteArray(length)
        var received = 0
        while (received < length) {
            val n = conn.bulkTransfer(input, data, received, length - received, 10000)
            if (n <= 0) break
            received += n
        }
        val csw = ByteArray(13)
        check(conn.bulkTransfer(input, csw, csw.size, 5000) == csw.size) { "Sem resposta do disco USB." }
        val status = csw[12].toInt() and 255
        check(status == 0 && received == length) { "Comando SCSI falhou (status $status; $received/$length bytes)." }
        return data
    }
    private fun be32(b: ByteArray, p: Int): Long =
        ((b[p].toLong() and 255) shl 24) or ((b[p+1].toLong() and 255) shl 16) or
        ((b[p+2].toLong() and 255) shl 8) or (b[p+3].toLong() and 255)
    private fun putBe32(b: ByteArray, p: Int, v: Int) {
        b[p]=(v ushr 24).toByte(); b[p+1]=(v ushr 16).toByte()
        b[p+2]=(v ushr 8).toByte(); b[p+3]=v.toByte()
    }
}
