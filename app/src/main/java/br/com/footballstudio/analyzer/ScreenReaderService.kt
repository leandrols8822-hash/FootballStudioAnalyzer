package br.com.footballstudio.analyzer

import android.app.*
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

class ScreenReaderService:Service(){
 private var projection:MediaProjection?=null
 private var display:VirtualDisplay?=null
 private var reader:ImageReader?=null
 private var lastDetected=""
 private var lastAt=0L
 private val projectionCallback=object:MediaProjection.Callback(){override fun onStop(){display?.release();display=null;reader?.close();reader=null;stopSelf()}}
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
  createNotification()
  val code=intent?.getIntExtra("resultCode",Activity.RESULT_CANCELED)?:Activity.RESULT_CANCELED
  val data=if(Build.VERSION.SDK_INT>=33)intent?.getParcelableExtra("data",Intent::class.java) else @Suppress("DEPRECATION") intent?.getParcelableExtra("data")
  if(code!=Activity.RESULT_OK||data==null){stopSelf();return START_NOT_STICKY}
  val manager=getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
  projection=manager.getMediaProjection(code,data);projection?.registerCallback(projectionCallback,null)
  val metrics=DisplayMetrics()
  @Suppress("DEPRECATION") (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
  reader=ImageReader.newInstance(metrics.widthPixels,metrics.heightPixels,PixelFormat.RGBA_8888,2)
  display=projection?.createVirtualDisplay("StudioAnalyzer",metrics.widthPixels,metrics.heightPixels,metrics.densityDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader?.surface,null,null)
  reader?.setOnImageAvailableListener({source->
   val image=source.acquireLatestImage()?:return@setOnImageAvailableListener
   try{val plane=image.planes[0];val buffer=plane.buffer;val pixelStride=plane.pixelStride;val rowStride=plane.rowStride;val rowPadding=rowStride-pixelStride*image.width
    val bitmap=Bitmap.createBitmap(image.width+rowPadding/pixelStride,image.height,Bitmap.Config.ARGB_8888);bitmap.copyPixelsFromBuffer(buffer)
    val cropped=Bitmap.createBitmap(bitmap,0,0,image.width,image.height);bitmap.recycle();recognize(cropped)
   }catch(_:Exception){}finally{image.close()}
  },null)
  return START_STICKY
 }
 private fun recognize(bitmap:Bitmap){
  val image=InputImage.fromBitmap(bitmap,0)
  TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image).addOnSuccessListener{result->
   val text=result.text.uppercase()
   val detected=when{
    text.contains("RESULTADO: CASA")||text.contains("VENCEDOR CASA")||text.contains("HOME WINS")->"CASA"
    text.contains("RESULTADO: VISITANTE")||text.contains("VENCEDOR VISITANTE")||text.contains("AWAY WINS")->"VISITANTE"
    text.contains("RESULTADO: EMPATE")||text.contains("DRAW")->"EMPATE"
    else->""
   }
   val now=System.currentTimeMillis()
   if(detected.isNotEmpty()&&(detected!=lastDetected||now-lastAt>15000)){lastDetected=detected;lastAt=now;sendBroadcast(Intent("br.com.footballstudio.analyzer.DETECTED").setPackage(packageName).putExtra("result",detected))}
  }.addOnCompleteListener{bitmap.recycle()}
 }
 private fun createNotification(){
  val channel="screen_reader"
  if(Build.VERSION.SDK_INT>=26){val manager=getSystemService(NotificationManager::class.java);manager.createNotificationChannel(NotificationChannel(channel,"Leitura da tela",NotificationManager.IMPORTANCE_LOW))}
  val notification=if(Build.VERSION.SDK_INT>=26)Notification.Builder(this,channel) else Notification.Builder(this)
  startForeground(7,notification.setContentTitle("Football Studio Analyzer").setContentText("Leitura de tela ativa").setSmallIcon(android.R.drawable.ic_menu_view).build())
 }
 override fun onDestroy(){display?.release();reader?.close();projection?.unregisterCallback(projectionCallback);projection?.stop();super.onDestroy()}
 override fun onBind(intent:Intent?):IBinder?=null
}