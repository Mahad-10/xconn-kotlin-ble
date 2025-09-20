package io.xconn.xconnble

import android.Manifest
import android.bluetooth.*
import android.content.Context
import android.util.Log
import androidx.annotation.RequiresPermission
import io.xconn.wampproto.messages.Message
import io.xconn.wampproto.serializers.CBORSerializer
import kotlinx.coroutines.channels.Channel
import java.util.*

class BlePeer(
    private val gatt: BluetoothGatt,
    private val writerChar: BluetoothGattCharacteristic,
    private val readerChar: BluetoothGattCharacteristic,
    context: Context
) : Peer {

    private val assembler = MessageAssembler()
    private val incoming = Channel<ByteArray>(Channel.UNLIMITED)
    private val messageQueue: Queue<ByteArray> = LinkedList()
    private var sending = false
    private val serializer = CBORSerializer()

    init {
        BleDispatcher.registerReaderCallback(readerChar.uuid) { bytes ->
            val msg = assembler.feed(bytes)
            msg?.let { incoming.trySend(it) }
        }
    }

    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    override suspend fun send(data: ByteArray) {
        messageQueue.clear()
        messageQueue.addAll(assembler.chunkMessage(data))
        sendNextChunk()
    }

    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    override suspend fun sendMessage(message: Message) {
        send(serializer.serialize(message) as ByteArray)
    }

    override suspend fun receive(): Any {
        return incoming.receive()
    }

    override suspend fun receiveMessage(): Message {
        return serializer.deserialize(incoming.receive())
    }

    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    override fun close() {
        try {
            gatt.disconnect()
            gatt.close()
        } catch (e: Exception) {
            Log.e("BLE_PEER", "Error closing GATT: ${e.message}")
        }
    }

    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    private fun sendNextChunk() {
        if (sending) return
        val chunk = messageQueue.poll() ?: return

        writerChar.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        writerChar.value = chunk

        val result = gatt.writeCharacteristic(writerChar)
        sending = result

        if (!result) {
            Log.e("BLE_PEER", "Failed to write chunk")
        }
    }

    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    fun onWriteCompleted() {
        sending = false
        sendNextChunk()
    }
}
