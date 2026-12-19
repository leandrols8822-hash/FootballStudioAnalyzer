package br.com.footballstudio.analyzer

import android.app.Activity
import android.content.*
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONArray

class MainActivity : AppCompatActivity() {
    private val requestCapture=4101
    private val prefs by lazy { getSharedPreferences("studio",MODE_PRIVATE) }
    private val results=mutableListOf<String>()
    private lateinit var status:TextView
    private lateinit var history:TextView
    private lateinit var stats:TextView
    private lateinit var trend:TextView
    private var receiver:BroadcastReceiver?=null
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);loadResults();buildScreen()
        receiver=object:BroadcastReceiver(){override fun onReceive(context:Context?,intent:Intent?){val detected=intent?.getStringExtra("result")?:return;status.text="Leitura identificada: $detected — confirme abaixo antes de registrar.";status.setTextColor(0xFFFFD166.toInt())}}
        ContextCompat.registerReceiver(this,receiver,IntentFilter("br.com.footballstudio.analyzer.DETECTED"),ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    private fun buildScreen(){
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(22,24,22,20);setBackgroundColor(0xFF090D18.toInt())}
        val scroll=ScrollView(this);val content=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};scroll.addView(content);root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        content.addView(label("FOOTBALL STUDIO",25,0xFFFFFFFF.toInt(),true));content.addView(label("ANALISADOR DE TENDÊNCIAS",12,0xFF94A3B8.toInt(),true));content.addView(space(20))
        val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(16,16,16,16);setBackgroundColor(0xFF151D2E.toInt())}
        panel.addView(label("MONITORAMENTO",13,0xFF94A3B8.toInt(),true));status=label("Captura desligada. Toque em ‘Ler tela’ para autorizar a leitura.",14,0xFFFFFFFF.toInt(),false);panel.addView(status)
        panel.addView(button("▶  LER TELA DO JOGO",0xFF334155.toInt()){requestScreenCapture()});\n        panel.addView(button("ABRIR FOOTBALL STUDIO",0xFF166534.toInt()){startActivity(Intent(this,WebGameActivity::class.java))});content.addView(panel);content.addView(space(18))
        content.addView(label("REGISTRAR RESULTADO",16,0xFFFFFFFF.toInt(),true));content.addView(label("Use estes botões para corrigir ou inserir um resultado manualmente.",12,0xFF94A3B8.toInt(),false))
        val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER}
        row.addView(button("CASA",0xFFB91C1C.toInt()){addResult("C")},LinearLayout.LayoutParams(0,54,1f));row.addView(spaceHorizontal(8))
        row.addView(button("EMPATE",0xFFB7791F.toInt()){addResult("E")},LinearLayout.LayoutParams(0,54,1f));row.addView(spaceHorizontal(8))
        row.addView(button("VISITANTE",0xFF1D4ED8.toInt()){addResult("V")},LinearLayout.LayoutParams(0,54,1f));content.addView(row);content.addView(space(18))
        content.addView(label("ESTATÍSTICAS",16,0xFFFFFFFF.toInt(),true));stats=label("",15,0xFFE2E8F0.toInt(),false);content.addView(stats)
        trend=label("",14,0xFFCBD5E1.toInt(),false);content.addView(trend);content.addView(space(14));content.addView(label("ÚLTIMOS RESULTADOS",16,0xFFFFFFFF.toInt(),true))
        history=label("",18,0xFFFFFFFF.toInt(),true);content.addView(history);content.addView(space(12))
        content.addView(button("DESFAZER ÚLTIMO",0xFF334155.toInt()){if(results.isNotEmpty()){results.removeAt(results.lastIndex);saveAndRefresh()}})
        content.addView(button("LIMPAR HISTÓRICO",0xFF334155.toInt()){results.clear();saveAndRefresh()});content.addView(space(14))
        content.addView(label("Aviso: tendências descrevem apenas o histórico. Não garantem nem preveem o próximo resultado. Jogue com responsabilidade.",11,0xFF94A3B8.toInt(),false))
        setContentView(root);refresh()
    }
    private fun requestScreenCapture(){val manager=getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager;startActivityForResult(manager.createScreenCaptureIntent(),requestCapture)}
    @Deprecated("Legacy result callback retained for broad Android compatibility")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==requestCapture&&resultCode==Activity.RESULT_OK&&data!=null){val service=Intent(this,ScreenReaderService::class.java).apply{putExtra("resultCode",resultCode);putExtra("data",data)}
            ContextCompat.startForegroundService(this,service);status.text="Leitura de tela autorizada. Quando o OCR identificar um resultado, confirme e registre manualmente.";status.setTextColor(0xFF86EFAC.toInt())
        }else status.text="Permissão de captura não concedida."
    }
    private fun addResult(value:String){results.add(value);saveAndRefresh()}
    private fun saveAndRefresh(){prefs.edit().putString("results",JSONArray(results).toString()).apply();refresh()}
    private fun loadResults(){val arr=JSONArray(prefs.getString("results","[]"));for(i in 0 until arr.length())results.add(arr.getString(i))}
    private fun refresh(){val total=results.size.coerceAtLeast(1);val c=results.count{it=="C"};val e=results.count{it=="E"};val v=results.count{it=="V"}
        stats.text="Rodadas registradas: ${results.size}\n🔴 CASA: $c (${pct(c,total,results.size)}%)\n🟡 EMPATE: $e (${pct(e,total,results.size)}%)\n🔵 VISITANTE: $v (${pct(v,total,results.size)}%)"
        history.text=if(results.isEmpty())"Ainda não há resultados." else results.takeLast(30).joinToString("  "){when(it){"C"->"🔴 C";"E"->"🟡 E";else->"🔵 V"}}
        val streak=results.asReversed().takeWhile{it==results.lastOrNull()}.size
        trend.text=if(results.isEmpty())"Adicione resultados para visualizar tendências." else "Sequência atual: ${streak}x ${results.last()}  •  Últimas 10: ${results.takeLast(10).joinToString("-")}"
    }
    private fun pct(n:Int,denominator:Int,actual:Int)=if(actual==0)"0" else String.format("%.1f",n*100.0/denominator)
    private fun label(text:String,size:Int,color:Int,bold:Boolean)=TextView(this).apply{this.text=text;textSize=size.toFloat();setTextColor(color);if(bold)setTypeface(null,1);setPadding(0,5,0,7)}
    private fun button(text:String,color:Int,action:()->Unit)=Button(this).apply{this.text=text;setTextColor(0xFFFFFFFF.toInt());backgroundTintList=android.content.res.ColorStateList.valueOf(color);textSize=12f;setOnClickListener{action()}}
    private fun space(h:Int)=View(this).apply{layoutParams=LinearLayout.LayoutParams(1,h)}
    private fun spaceHorizontal(w:Int)=View(this).apply{layoutParams=LinearLayout.LayoutParams(w,1)}
    override fun onDestroy(){receiver?.let{unregisterReceiver(it)};super.onDestroy()}
}