package io.aetherwake.sky.content

import android.content.Context
import android.content.pm.ApplicationInfo
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.nio.ByteOrder

private class AndroidScoreWorker(private val app:Context):ScoreWorker {
    private val debuggable=(app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE)!=0
    private val thread=HandlerThread("Aetherwake score",Process.THREAD_PRIORITY_BACKGROUND)
    private val handler=withRollback({ thread.quitSafely() }) {
        thread.start()
        Handler(thread.looper)
    }

    override fun post(task:()->Unit)=handler.post { task() }
    override fun decode(resource:Int,data:ShortArray,publish:(Int)->Boolean)=
        ScoreDecoder.decode(app,resource,data,publish)
    override fun now()=SystemClock.elapsedRealtimeNanos()
    override fun report(message:String,error:Exception?) {
        if(error!=null)Log.e("Aetherwake",message,error)
        else if(debuggable)Log.i("Aetherwake",message)
    }
    override fun close() {
        closeAll({ handler.removeCallbacksAndMessages(null) },{ thread.quitSafely() })
    }
}

/** Blocking Vorbis decoder for the score worker. Only the prefix passed to
 * publish is ready to read. All counts are 48 kHz stereo frames, not shorts. */
internal object ScoreDecoder {
    fun open(context:Context,tracks:IntArray,starts:FloatArray):FlightScore {
        val worker=AndroidScoreWorker(context.applicationContext)
        return withRollback(worker::close) { FlightScore(tracks,starts,worker) }
    }

    fun decode(context:Context,resource:Int,dst:ShortArray,publish:(frames:Int)->Boolean):Int {
        require(dst.isNotEmpty() && dst.size%2==0)
        val source=MediaExtractor()
        try {
            context.resources.openRawResourceFd(resource).use {
                source.setDataSource(it.fileDescriptor,it.startOffset,it.length)
            }
            val format=source.getTrackFormat(0)
            check(format.getString(MediaFormat.KEY_MIME)==MediaFormat.MIMETYPE_AUDIO_VORBIS)
            checkStereo(format)
            source.selectTrack(0)
            val codec=MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_VORBIS)
            try {
                format.setInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT)
                codec.configure(format,null,null,0)
                codec.start()
                return drain(source,codec,ScoreResampler(dst),publish)
            } finally {
                codec.release()
            }
        } finally {
            source.release()
        }
    }

    private fun checkStereo(format:MediaFormat) {
        check(format.getInteger(MediaFormat.KEY_SAMPLE_RATE)==44100 &&
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)==2) { "Expected stereo 44.1 kHz score" }
    }

    private fun drain(source:MediaExtractor,codec:MediaCodec,pcm:ScoreResampler,
                      publish:(Int)->Boolean):Int {
        val info=MediaCodec.BufferInfo()
        var sentEnd=false
        var published=0
        var lastProgress=System.nanoTime()
        while(true) {
            // Feed and drain together. Waiting on an input buffer while the
            // decoder is full would add a timeout to every packet.
            val input=if(sentEnd)-1 else codec.dequeueInputBuffer(0)
            if(input>=0) {
                val buffer=checkNotNull(codec.getInputBuffer(input))
                val size=source.readSampleData(buffer,0)
                if(size<0) {
                    codec.queueInputBuffer(input,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    sentEnd=true
                } else {
                    codec.queueInputBuffer(input,0,size,source.sampleTime,0)
                    source.advance()
                }
            }
            val output=codec.dequeueOutputBuffer(info,if(input<0)2000L else 0L)
            if(output>=0) {
                try {
                    if(info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0) {
                        check(info.size%4==0) { "Incomplete stereo PCM frame" }
                        val buffer=checkNotNull(codec.getOutputBuffer(output))
                        buffer.limit(info.offset+info.size).position(info.offset)
                        pcm.put(buffer.order(ByteOrder.nativeOrder()).asShortBuffer())
                    }
                } finally {
                    codec.releaseOutputBuffer(output,false)
                }
                val end=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                if(end)pcm.finish()
                val done=end || pcm.full
                if(pcm.frames-published>=4800 || done && pcm.frames>published) {
                    published=pcm.frames
                    if(!publish(published))return published
                }
                if(done) {
                    check(pcm.frames>0) { "Empty score" }
                    return pcm.frames
                }
                lastProgress=System.nanoTime()
            } else if(output==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val format=codec.outputFormat
                checkStereo(format)
                check(format.getInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT)
                    ==AudioFormat.ENCODING_PCM_16BIT) { "Expected PCM16 score output" }
            } else if(System.nanoTime()-lastProgress>5_000_000_000L) {
                error("Score decoder stalled")
            }
        }
    }
}
