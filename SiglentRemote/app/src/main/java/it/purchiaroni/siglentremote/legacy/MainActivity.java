package it.purchiaroni.siglentremote.legacy;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.PixelFormat;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private final int BLUE=Color.rgb(77,132,190), CYAN=Color.rgb(0,174,226), YELLOW=Color.YELLOW;
    private LinearLayout root, favoriteList;
    private EditText reqV, reqA;
    private TextView actualV, actualA, actualW, header, message;
    private Button power;
    private boolean graphVisible=false, graphRunning=false;
    private long graphStart=0;
    private int graphInterval=1000;
    private final ArrayList<float[]> samples=new ArrayList<>();
    private TextView graphValue, graphInfo;
    private GraphView graphView;
    private final Runnable graphPoll=new Runnable(){@Override public void run(){
        if(!active||!graphVisible||!graphRunning)return;
        if(!busy)graphRead();
        ui.postDelayed(this,graphInterval);
    }};
    private String ip, port;
    private String detectedName="Alimentatore non identificato";
    private boolean compatible=false, demo=false;
    private double demoV=12.0, demoA=1.0;
    private boolean outputOn=false, outputKnown=false, active=false, busy=false;
    
    private final ArrayList<JSONObject> favorites=new ArrayList<>();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Runnable poll=new Runnable(){@Override public void run(){if(active){if(!graphVisible&&!busy&&compatible)perform("POLL",0,0);ui.postDelayed(this,2000);}}};

    @Override public void onCreate(Bundle b){super.onCreate(b);ip=getPreferences(0).getString("ip","192.168.1.103");port=getPreferences(0).getString("port","5025");load();build();}
    private GradientDrawable shape(int color,int stroke,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(2),stroke);return d;}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);}
    private TextView text(String value,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private LinearLayout.LayoutParams weight(int w){return new LinearLayout.LayoutParams(0,-2,w);}
    private void addGap(LinearLayout l,int h){View v=new View(this);l.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
    // Disegni vettoriali: non dipendono dal font o dalla versione Android.
    private class IconView extends View {
        final String kind;
        final Paint pen=new Paint(3);
        IconView(String kind, String description, Runnable action){super(MainActivity.this);this.kind=kind;setContentDescription(description);setOnClickListener(v->action.run());}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();
            c.drawColor(Color.BLACK);c.save();c.translate((w-32f*getResources().getDisplayMetrics().density)/2,(h-32f*getResources().getDisplayMetrics().density)/2);
            float scale=getResources().getDisplayMetrics().density;c.scale(scale,scale);pen.setColor(YELLOW);pen.setStrokeWidth(2.4f);pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);pen.setStyle(Paint.Style.STROKE);
            switch(kind){
                case "save": // dischetto
                    c.drawRoundRect(new android.graphics.RectF(5,4,27,28),2,2,pen);c.drawRect(10,4,22,12,pen);c.drawRect(10,18,23,28,pen);c.drawLine(19,5,19,11,pen);break;
                case "trash": // cestino
                    c.drawLine(8,9,24,9,pen);c.drawLine(13,6,19,6,pen);c.drawRect(10,11,22,26,pen);c.drawLine(14,14,14,23,pen);c.drawLine(18,14,18,23,pen);break;
                case "edit": // matita
                    c.drawLine(8,23,22,9,pen);c.drawLine(12,26,26,12,pen);c.drawLine(22,9,26,12,pen);c.drawLine(8,23,7,27,pen);c.drawLine(7,27,12,26,pen);break;
                case "apply": // freccia verso destra
                    pen.setStyle(Paint.Style.FILL);Path arrow=new Path();arrow.moveTo(4,12);arrow.lineTo(19,12);arrow.lineTo(19,6);arrow.lineTo(29,16);arrow.lineTo(19,26);arrow.lineTo(19,20);arrow.lineTo(4,20);arrow.close();c.drawPath(arrow,pen);break;
                case "link": // maglie di catena
                    c.save();c.rotate(-42,16,16);c.drawRoundRect(new android.graphics.RectF(4,11,19,21),5,5,pen);c.drawRoundRect(new android.graphics.RectF(13,11,28,21),5,5,pen);c.restore();break;
            }c.restore();
        }
    }
    private void addIcon(LinearLayout row,String kind,String description,Runnable action){
        IconView v=new IconView(kind,description,action);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(40),dp(40));p.leftMargin=dp(5);row.addView(v,p);
    }
    private EditText numeric(String value){EditText e=new EditText(this);e.setSingleLine(true);e.setText(value);e.setTextSize(19);e.setTextColor(Color.BLACK);e.setGravity(Gravity.CENTER);e.setSelectAllOnFocus(true);e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);e.setPadding(dp(3),0,dp(3),0);e.setBackground(shape(Color.WHITE,Color.rgb(175,175,175),1));return e;}
    private void build(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(7),dp(7),dp(7),dp(9));root.setBackground(shape(BLUE,Color.rgb(45,67,96),0));scroll.addView(root);setContentView(scroll);
        LinearLayout head=horizontal();LinearLayout titleArea=new LinearLayout(this);titleArea.setOrientation(LinearLayout.VERTICAL);titleArea.setPadding(dp(3),dp(5),dp(3),dp(5));titleArea.setBackground(shape(Color.rgb(255,211,176),Color.rgb(40,45,50),0));header=text(detectedName,22,Color.BLACK,true);TextView address=text(demo?"SIMULATION - no hardware":ip+":"+port,14,Color.BLACK,false);titleArea.addView(header);titleArea.addView(address);titleArea.setOnClickListener(v->editConnection());head.addView(titleArea,weight(1));addIcon(head,"link","Verifica connessione",()->perform("IDENTITY",0,0));root.addView(head);
        addGap(root,5);root.addView(text("Requested output",16,Color.WHITE,false));
        LinearLayout request=horizontal();reqV=numeric(getPreferences(0).getString("reqv","12.000"));reqA=numeric(getPreferences(0).getString("reqa","1.000"));request.addView(reqV,weight(1));View gap=new View(this);request.addView(gap,new LinearLayout.LayoutParams(dp(9),1));request.addView(reqA,weight(1));addIcon(request,"apply","Applica tensione e corrente",()->applyValues());addIcon(request,"save","Salva valori richiesti",()->saveRequested());root.addView(request);
        addGap(root,5);root.addView(text("Actual output",16,Color.WHITE,false));
        LinearLayout actual=horizontal();actualV=text("— V",16,Color.BLACK,true);actualA=text("— A",16,Color.BLACK,true);actualW=text("— W",16,Color.BLACK,true);
        for(TextView t:new TextView[]{actualV,actualA,actualW}){t.setBackground(shape(YELLOW,0,0));t.setPadding(0,dp(8),0,dp(8));}
        actual.addView(actualV,weight(1));View gap2=new View(this);actual.addView(gap2,new LinearLayout.LayoutParams(dp(5),1));actual.addView(actualA,weight(1));View gap3=new View(this);actual.addView(gap3,new LinearLayout.LayoutParams(dp(5),1));actual.addView(actualW,weight(1));root.addView(actual);
        addGap(root,14);power=new Button(this);power.setAllCaps(false);power.setTextSize(19);power.setOnClickListener(v->{if(!outputKnown){message.setText("Attendi la lettura dello stato uscita");return;}perform("OUTPUT",outputOn?0:1,0);});updatePowerButton();LinearLayout controls=horizontal();controls.setGravity(Gravity.CENTER);LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(dp(130),dp(50));controls.addView(power,pp);
        Button chartButton=new Button(this);chartButton.setAllCaps(false);chartButton.setText("Grafico");chartButton.setTextSize(17);chartButton.setTextColor(YELLOW);Drawable chartIcon=graphSymbol();chartIcon.setBounds(0,0,dp(23),dp(23));chartButton.setCompoundDrawables(chartIcon,null,null,null);chartButton.setCompoundDrawablePadding(dp(5));chartButton.setOnClickListener(v->openGraph());chartButton.setBackground(shape(Color.BLACK,Color.rgb(160,160,160),7));LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(dp(130),dp(50));gp.leftMargin=dp(12);controls.addView(chartButton,gp);root.addView(controls);
        message=text("Tocca il simbolo di collegamento per verificare la connessione",12,Color.WHITE,false);message.setPadding(dp(2),dp(7),dp(2),dp(7));root.addView(message);
        // Versione a sinistra (1/3), banner web a destra (2/3).
        LinearLayout infoRow=horizontal();
        TextView version=text("Legacy 1.0",12,Color.BLACK,true);
        version.setSingleLine(true);
        version.setPadding(dp(2),dp(6),dp(2),dp(6));
        version.setBackground(shape(Color.rgb(255,211,176),0,3));
        infoRow.addView(version,new LinearLayout.LayoutParams(0,-2,1));
        TextView site=text("www.purchiaroni.com",12,Color.rgb(12,32,88),true);
        site.setSingleLine(true);
        site.setEllipsize(android.text.TextUtils.TruncateAt.END);
        site.setPaintFlags(site.getPaintFlags()|Paint.UNDERLINE_TEXT_FLAG);
        site.setPadding(dp(2),dp(6),dp(2),dp(6));
        site.setBackground(shape(Color.rgb(255,211,176),0,3));
        site.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://www.purchiaroni.com")));}catch(Exception e){Toast.makeText(this,"Browser non disponibile",Toast.LENGTH_SHORT).show();}});
        LinearLayout.LayoutParams siteParams=new LinearLayout.LayoutParams(0,-2,2);
        siteParams.leftMargin=dp(5);
        infoRow.addView(site,siteParams);
        root.addView(infoRow);
        TextView privacy=text("Privacy Policy",14,Color.WHITE,true);
        privacy.setPaintFlags(privacy.getPaintFlags()|Paint.UNDERLINE_TEXT_FLAG);
        privacy.setPadding(0,dp(5),0,dp(5));
        privacy.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://www.purchiaroni.com/PSURemote/privacy.html")));}catch(Exception e){alert("Browser non disponibile");}});
        root.addView(privacy);
        addGap(root,9);favoriteList=new LinearLayout(this);favoriteList.setOrientation(LinearLayout.VERTICAL);favoriteList.setPadding(dp(5),dp(7),dp(5),dp(7));favoriteList.setBackground(shape(CYAN,Color.rgb(38,69,110),0));LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,0,1);root.addView(favoriteList,fp);renderFavorites();if(demo){reqV.setText(String.format(Locale.US,"%.3f",demoV));reqA.setText(String.format(Locale.US,"%.3f",demoA));refreshDemo();}
    }
    private void openGraph(){
        graphVisible=true;graphRunning=true;graphStart=android.os.SystemClock.elapsedRealtime();samples.clear();
        LinearLayout page=new LinearLayout(this);page.setOrientation(1);page.setPadding(dp(10),dp(10),dp(10),dp(10));page.setBackgroundColor(BLUE);
        LinearLayout top=horizontal();Button back=new Button(this);back.setText("← Indietro");back.setAllCaps(false);back.setOnClickListener(v->closeGraph());top.addView(back);TextView title=text(demo?"DEMO - Corrente nel tempo":"Corrente nel tempo",19,Color.WHITE,true);top.addView(title,weight(1));page.addView(top);
        LinearLayout settings=horizontal();TextView label=text("Campionamento",14,Color.WHITE,false);settings.addView(label,weight(1));
        Spinner interval=new Spinner(this);String[] choices={"200 ms","500 ms","1 s","2 s","5 s"};int[] delays={200,500,1000,2000,5000};ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,choices);interval.setAdapter(adapter);int selected=2;for(int i=0;i<delays.length;i++)if(graphInterval==delays[i])selected=i;interval.setSelection(selected);interval.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){graphInterval=delays[pos];ui.removeCallbacks(graphPoll);if(graphRunning&&graphVisible)ui.post(graphPoll);}});settings.addView(interval);page.addView(settings);
        graphValue=text("— A",24,YELLOW,true);page.addView(graphValue);graphInfo=text("In attesa della prima misura",13,Color.WHITE,false);page.addView(graphInfo);
        graphView=new GraphView(this);page.addView(graphView,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout bottom=horizontal();Button pause=new Button(this);pause.setAllCaps(false);pause.setText("Pausa");pause.setOnClickListener(v->{graphRunning=!graphRunning;pause.setText(graphRunning?"Pausa":"Riprendi");ui.removeCallbacks(graphPoll);if(graphRunning)ui.post(graphPoll);});bottom.addView(pause,weight(1));Button clear=new Button(this);clear.setAllCaps(false);clear.setText("Azzera");clear.setOnClickListener(v->{samples.clear();graphStart=android.os.SystemClock.elapsedRealtime();graphView.invalidate();graphInfo.setText("0 campioni");});bottom.addView(clear,weight(1));page.addView(bottom);
        setContentView(page);ui.removeCallbacks(graphPoll);ui.post(graphPoll);
    }
    private void closeGraph(){graphVisible=false;graphRunning=false;ui.removeCallbacks(graphPoll);build();}
    @Override public void onBackPressed(){if(graphVisible)closeGraph();else super.onBackPressed();}
    private void graphRead(){
        if(demo){long now=android.os.SystemClock.elapsedRealtime();double a=demoCurrent();samples.add(new float[]{(now-graphStart)/1000f,(float)a});if(samples.size()>5000)samples.remove(0);graphValue.setText(String.format(Locale.US,"%.3f A",a));graphInfo.setText("DEMO - "+samples.size()+" campioni");graphView.invalidate();return;}
        if(busy||!compatible)return;busy=true;final String host=ip;final int tcp;try{tcp=Integer.parseInt(port);}catch(Exception e){busy=false;return;}
        worker.execute(()->{try{double a=parse(query(host,tcp,"MEASure:CURRent? CH1"));long now=android.os.SystemClock.elapsedRealtime();try{send(host,tcp,"*UNLOCK");}catch(Exception ignored){}ui.post(()->{busy=false;if(!graphVisible)return;if(isFinite(a)){samples.add(new float[]{(now-graphStart)/1000f,(float)a});if(samples.size()>5000)samples.remove(0);graphValue.setText(String.format(Locale.US,"%.3f A",a));graphInfo.setText(samples.size()+" campioni · "+String.format(Locale.US,"%.1f s",(now-graphStart)/1000f));graphView.invalidate();}});}catch(Exception e){ui.post(()->{busy=false;if(graphVisible)graphInfo.setText("Lettura non riuscita: "+e.getMessage());});}});
    }
    private class GraphView extends View{
        final Paint p=new Paint(3);GraphView(Context context){super(context);setBackgroundColor(Color.rgb(15,30,48));}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight(),left=dp(54),right=w-dp(12),top=dp(20),bottom=h-dp(43);if(right<=left||bottom<=top)return;
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(Color.rgb(85,104,125));for(int i=0;i<=4;i++){float y=top+(bottom-top)*i/4f;c.drawLine(left,y,right,y,p);}for(int i=0;i<=5;i++){float x=left+(right-left)*i/5f;c.drawLine(x,top,x,bottom,p);}
            float maxA=0.1f;for(float[] pt:samples)maxA=Math.max(maxA,pt[1]*1.12f);float maxT=samples.isEmpty()?10:samples.get(samples.size()-1)[0];maxT=Math.max(10,maxT);float minT=Math.max(0,maxT-120);float span=Math.max(10,maxT-minT);
            p.setStyle(Paint.Style.FILL);p.setTextSize(dp(11));p.setColor(Color.WHITE);for(int i=0;i<=4;i++){float y=bottom-(bottom-top)*i/4f;c.drawText(String.format(Locale.US,"%.2f",maxA*i/4f),dp(4),y+dp(4),p);}for(int i=0;i<=5;i++){float x=left+(right-left)*i/5f;c.drawText(String.format(Locale.US,"%.0fs",minT+span*i/5f),x-dp(10),bottom+dp(19),p);}c.drawText("Corrente (A)",left,dp(13),p);
            Path path=new Path();boolean first=true;for(float[] pt:samples){if(pt[0]<minT)continue;float x=left+(pt[0]-minT)/span*(right-left);float y=bottom-Math.max(0,pt[1])/maxA*(bottom-top);if(first){path.moveTo(x,y);first=false;}else path.lineTo(x,y);}p.setStyle(Paint.Style.STROKE);p.setColor(YELLOW);p.setStrokeWidth(dp(2));c.drawPath(path,p);
        }
    }
    private void editConnection(){if(busy){alert("Attendi il completamento dell’operazione");return;}LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(18),dp(6),dp(18),0);EditText ipField=new EditText(this),portField=new EditText(this);ipField.setSingleLine(true);ipField.setText(ip);ipField.setHint("Indirizzo IP");portField.setSingleLine(true);portField.setText(port);portField.setHint("Porta TCP");portField.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);box.addView(ipField);box.addView(portField);new AlertDialog.Builder(this).setTitle("Connessione alimentatore").setView(box).setNegativeButton("Annulla",null).setNeutralButton("DEMO MODE",(d,w)->{if(busy){alert("Attendi il completamento dell’operazione");return;}demo=true;compatible=true;outputOn=false;outputKnown=true;demoV=12;demoA=1;detectedName="DEMO MODE";build();}).setPositiveButton("Salva",(d,w)->{if(busy){alert("Attendi il completamento dell’operazione");return;}String h=ipField.getText().toString().trim(),p=portField.getText().toString().trim();try{int n=Integer.parseInt(p);if(h.isEmpty()||n<1||n>65535)throw new Exception();demo=false;outputOn=false;ip=h;port=p;compatible=false;detectedName="Alimentatore non identificato";outputKnown=false;getPreferences(0).edit().putString("ip",ip).putString("port",port).apply();build();perform("IDENTITY",0,0);}catch(Exception e){alert("Indirizzo o porta non validi");}}).show();}
    private double valid(EditText e,double max){double n=Double.parseDouble(e.getText().toString().trim().replace(',','.'));if(!isFinite(n)||n<0||n>max)throw new IllegalArgumentException("Valore fuori intervallo: 0–"+max);return n;}
    private void applyValues(){try{perform("SET",valid(reqV,30),valid(reqA,5));}catch(Exception e){alert("Controlla i valori richiesti: "+e.getMessage());}}
    private void saveRequested(){try{addFavorite(valid(reqV,30),valid(reqA,5));}catch(Exception e){alert("Valori richiesti non validi: "+e.getMessage());}}
    private void addFavorite(double v,double a){try{JSONObject f=new JSONObject();f.put("v",v);f.put("a",a);favorites.add(f);persist();renderFavorites();}catch(Exception e){alert(e.getMessage());}}
    private void renderFavorites(){favoriteList.removeAllViews();Collections.sort(favorites,(x,y)->{int v=Double.compare(x.optDouble("v"),y.optDouble("v"));return v!=0?v:Double.compare(x.optDouble("a"),y.optDouble("a"));});for(JSONObject f:new ArrayList<>(favorites)){
        double v=f.optDouble("v"),a=f.optDouble("a");LinearLayout row=horizontal();TextView pair=text(String.format(Locale.US,"%.3fV   %.3fA",v,a),18,Color.BLACK,false);pair.setBackground(shape(Color.rgb(255,187,0),Color.rgb(61,83,103),0));pair.setPadding(dp(3),dp(5),dp(3),dp(5));pair.setOnClickListener(view->{reqV.setText(String.format(Locale.US,"%.3f",v));reqA.setText(String.format(Locale.US,"%.3f",a));perform("SET",v,a);});row.addView(pair,weight(1));addIcon(row,"edit","Modifica preferito",()->editFavorite(f));addIcon(row,"trash","Elimina preferito",()->{favorites.remove(f);persist();renderFavorites();});favoriteList.addView(row);addGap(favoriteList,2);}}
    private void editFavorite(JSONObject f){LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(16),0,dp(16),0);EditText v=numeric(String.format(Locale.US,"%.3f",f.optDouble("v"))),a=numeric(String.format(Locale.US,"%.3f",f.optDouble("a")));panel.addView(text("Tensione (V)",16,Color.BLACK,false));panel.addView(v);panel.addView(text("Corrente (A)",16,Color.BLACK,false));panel.addView(a);new AlertDialog.Builder(this).setTitle("Modifica preferito").setView(panel).setNegativeButton("Annulla",null).setPositiveButton("Salva",(d,w)->{try{f.put("v",valid(v,30));f.put("a",valid(a,5));persist();renderFavorites();}catch(Exception e){alert(e.getMessage());}}).show();}
    private double demoCurrent(){return outputOn?Math.min(demoA,demoV/(15.0+3.0*Math.sin(android.os.SystemClock.elapsedRealtime()/1800.0))):0;}
    private void refreshDemo(){double a=demoCurrent();double v=outputOn?Math.min(demoV,a*(15.0+3.0*Math.sin(android.os.SystemClock.elapsedRealtime()/1800.0))):0;actualV.setText(String.format(Locale.US,"%.3fV",v));actualA.setText(String.format(Locale.US,"%.3fA",a));actualW.setText(String.format(Locale.US,"%.2fW",v*a));message.setText("DEMO MODE - simulated measurements");updatePowerButton();}
    private void perform(String op,double v,double a){
        if(demo){if(op.equals("SET")){demoV=v;demoA=a;}else if(op.equals("OUTPUT")){outputOn=v>0;}refreshDemo();return;}
        if((op.equals("SET")||op.equals("OUTPUT"))&&!compatible){message.setText("Identifica prima un alimentatore compatibile");return;}
        if(busy){if(!op.equals("POLL"))message.setText("Attendi il completamento dell'operazione");return;}
        busy=true;final String host=ip;final int tcp;
        try{tcp=Integer.parseInt(port);}catch(Exception e){busy=false;alert("Porta non valida");return;}
        worker.execute(()->{
            String result="";boolean measured=false,settingsRead=false;double mv=0,ma=0,sv=0,sa=0;
            boolean changedOutput=false,outputState=false;
            try{
                if(op.equals("IDENTITY"))result=query(host,tcp,"*IDN?");
                else if(op.equals("SET")){
                    // Invia i due setpoint nella stessa sessione TCP, evitando
                    // che la chiusura immediata della prima socket faccia perdere
                    // il comando di corrente alla successiva connessione.
                    sendSetpoints(host,tcp,v,a);
                    result=String.format(Locale.US,"Comandi inviati: %.3f V / %.3f A",v,a);
                    getPreferences(0).edit().putString("reqv",String.format(Locale.US,"%.3f",v)).putString("reqa",String.format(Locale.US,"%.3f",a)).apply();
                }
                else if(op.equals("OUTPUT")){
                    send(host,tcp,v>0?"OUTPut CH1,ON":"OUTPut CH1,OFF");
                    result="Comando uscita "+(v>0?"ON":"OFF")+" inviato";
                }
                else if(op.equals("POLL")){
                    mv=parse(query(host,tcp,"MEASure:VOLTage? CH1"));
                    ma=parse(query(host,tcp,"MEASure:CURRent? CH1"));
                    if(!isFinite(mv)||!isFinite(ma))throw new IOException("Misure non valide");
                    measured=true;
                    // Legge anche i setpoint del pannello frontale. Una mancata
                    // risposta non invalida le misure gia acquisite.
                    try{
                        sv=parse(query(host,tcp,"CH1:VOLTage?"));
                        sa=parse(query(host,tcp,"CH1:CURRent?"));
                        if(isFinite(sv)&&isFinite(sa))settingsRead=true;
                    }catch(Exception ignored){}
                    // Il mancato supporto della lettura dello stato non invalida le misure.
                    try{outputState=readOutputState(host,tcp);changedOutput=true;}catch(IOException ignored){}
                }
                // *UNLOCK può causare una chiusura TCP sullo strumento: non
                // trasformarla in un falso errore di un comando già applicato.
                try{send(host,tcp,"*UNLOCK");}catch(IOException ignored){}
                final String r=result;final boolean m=measured,co=changedOutput,os=outputState,sr=settingsRead;
                final double fv=mv,fa=ma,fsv=sv,fsa=sa;
                ui.post(()->{busy=false;
                    if(op.equals("IDENTITY")){
                        String[] fields=r.split(",",-1);
                        String maker=fields.length>0?fields[0].trim():"";
                        String model=fields.length>1?fields[1].trim():"";
                        if(maker.isEmpty()||model.isEmpty()){
                            compatible=false;detectedName="Identificazione non valida";
                        }else{
                            detectedName=maker+" "+model;
                            // Profilo SCPI collaudato sul modello SPD1305X.
                            compatible=maker.toUpperCase(Locale.US).contains("SIGLENT") && model.equalsIgnoreCase("SPD1305X");
                        }
                        header.setText(detectedName);
                        outputKnown=false;updatePowerButton();
                    }
                    if(m){actualV.setText(String.format(Locale.US,"%.3fV",fv));actualA.setText(String.format(Locale.US,"%.3fA",fa));actualW.setText(String.format(Locale.US,"%.2fW",fv*fa));}
                    if(sr){
                        // Non sovrascrivere i valori mentre l'utente li sta editando.
                        if(!reqV.hasFocus())reqV.setText(String.format(Locale.US,"%.3f",fsv));
                        if(!reqA.hasFocus())reqA.setText(String.format(Locale.US,"%.3f",fsa));
                    }
                    if(co){outputOn=os;outputKnown=true;updatePowerButton();}
                    if(op.equals("OUTPUT")){outputKnown=false;updatePowerButton();}
                    if(op.equals("IDENTITY"))message.setText(compatible?"Connesso: profilo SPD1305X":"Identificato, ma profilo SCPI non ancora supportato");
                    else if(!op.equals("POLL"))message.setText("OK: "+r);
                });
            }catch(Exception e){
                try{send(host,tcp,"*UNLOCK");}catch(Exception ignored){}
                final String err=e.getMessage();ui.post(()->{busy=false;
                    if(op.equals("IDENTITY")){compatible=false;detectedName="Alimentatore non raggiungibile";header.setText(detectedName);outputKnown=false;updatePowerButton();}
                    message.setText("Connessione: "+err);
                    if(!op.equals("POLL"))alert("Comunicazione non riuscita: "+err);
                });
            }
        });
    }
    // SYSTem:STATus? returns a hexadecimal bitmask; bit 4 represents CH1 output.
    private boolean readOutputState(String h,int p)throws IOException{
        String st=query(h,p,"SYSTem:STATus?").trim().replace("0x","").replace("0X","");
        try{return (Integer.parseInt(st,16)&0x10)!=0;}
        catch(NumberFormatException e){throw new IOException("Stato uscita non valido: "+st,e);}
    }
    // Icona power vettoriale, indipendente dai glifi Unicode del telefono.
    private Drawable graphSymbol(){
        return new Drawable(){final Paint p=new Paint(3);
            @Override public void draw(Canvas c){android.graphics.Rect b=getBounds();float x=b.left,y=b.top,w=b.width(),h=b.height();p.setColor(YELLOW);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(2f,w/12));p.setStrokeJoin(Paint.Join.ROUND);Path path=new Path();path.moveTo(x+w*.08f,y+h*.85f);path.lineTo(x+w*.34f,y+h*.57f);path.lineTo(x+w*.52f,y+h*.72f);path.lineTo(x+w*.75f,y+h*.25f);path.lineTo(x+w*.92f,y+h*.34f);c.drawPath(path,p);c.drawLine(x+w*.08f,y+h*.12f,x+w*.08f,y+h*.9f,p);c.drawLine(x+w*.08f,y+h*.9f,x+w*.96f,y+h*.9f,p);}
            @Override public void setAlpha(int a){p.setAlpha(a);}
            @Override public void setColorFilter(android.graphics.ColorFilter f){p.setColorFilter(f);}
            @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
    }
    private Drawable powerSymbol(final int color){
        return new Drawable(){
            private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas canvas){
                android.graphics.Rect b=getBounds();
                float cx=b.exactCenterX(),cy=b.exactCenterY();
                float r=Math.min(b.width(),b.height())*0.36f;
                p.setColor(color);p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(2f,r*0.20f));p.setStrokeCap(Paint.Cap.ROUND);
                android.graphics.RectF arc=new android.graphics.RectF(cx-r,cy-r,cx+r,cy+r);
                canvas.drawArc(arc,-45,270,false,p);
                canvas.drawLine(cx,cy-r*1.22f,cx,cy+r*0.05f,p);
            }
            @Override public void setAlpha(int alpha){p.setAlpha(alpha);}
            @Override public void setColorFilter(android.graphics.ColorFilter filter){p.setColorFilter(filter);}
            @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
            @Override public int getIntrinsicWidth(){return dp(22);}
            @Override public int getIntrinsicHeight(){return dp(22);}
        };
    }
    private void updatePowerButton(){
        if(power==null)return;
        power.setText(!outputKnown?"On/Off  ···":outputOn?"ON":"OFF");
        Drawable symbol=powerSymbol(outputOn?Color.WHITE:Color.rgb(50,50,50));
        symbol.setBounds(0,0,dp(22),dp(22));
        power.setCompoundDrawables(symbol,null,null,null);
        power.setCompoundDrawablePadding(dp(9));
        power.setTextColor(outputOn?Color.WHITE:Color.rgb(50,50,50));
        power.setBackground(shape(outputOn?Color.rgb(22,128,60):Color.rgb(216,216,216),Color.rgb(160,160,160),7));
    }
    private static boolean isFinite(double n){return !Double.isNaN(n) && !Double.isInfinite(n);}
    private double parse(String r){return Double.parseDouble(r.trim().replaceAll("[^0-9eE+\\-.]",""));}
    private void sendSetpoints(String h,int p,double volts,double amps)throws IOException{
        try(Socket s=new Socket()){
            s.connect(new InetSocketAddress(h,p),2500);
            s.setSoTimeout(3000);
            java.io.OutputStream out=s.getOutputStream();
            out.write((String.format(Locale.US,"CH1:VOLTage %.3f",volts)+"\n").getBytes("US-ASCII"));
            out.flush();
            // Piccolo intervallo per l'elaborazione SCPI dello strumento.
            try{Thread.sleep(120);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("Invio interrotto",e);}
            out.write((String.format(Locale.US,"CH1:CURRent %.3f",amps)+"\n").getBytes("US-ASCII"));
            out.flush();
            try{Thread.sleep(180);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("Invio interrotto",e);}
        }
    }
    private void send(String h,int p,String cmd)throws IOException{try(Socket s=new Socket()){s.connect(new InetSocketAddress(h,p),2500);s.setSoTimeout(2500);s.getOutputStream().write((cmd+"\n").getBytes("US-ASCII"));s.getOutputStream().flush();}}
    private String query(String h,int p,String cmd)throws IOException{
        IOException last=null;
        for(int attempt=0;attempt<2;attempt++){
            try(Socket s=new Socket()){
                s.connect(new InetSocketAddress(h,p),2500);s.setSoTimeout(3000);
                s.getOutputStream().write((cmd+"\n").getBytes("US-ASCII"));s.getOutputStream().flush();
                BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream(),"US-ASCII"));
                String line=r.readLine();if(line==null)throw new IOException("Risposta vuota a "+cmd);
                return line.trim();
            }catch(IOException e){last=e;if(attempt==0)try{Thread.sleep(150);}catch(InterruptedException ie){Thread.currentThread().interrupt();throw e;}}
        }
        throw last;
    }
    private void persist(){JSONArray arr=new JSONArray();for(JSONObject f:favorites)arr.put(f);getPreferences(0).edit().putString("favorites",arr.toString()).apply();}
    private void load(){try{JSONArray arr=new JSONArray(getPreferences(0).getString("favorites","[]"));for(int i=0;i<arr.length();i++)favorites.add(arr.getJSONObject(i));}catch(Exception ignored){}}
    private void alert(String s){new AlertDialog.Builder(this).setMessage(s).setPositiveButton("OK",null).show();}
    @Override protected void onResume(){super.onResume();active=true;ui.removeCallbacks(poll);ui.postDelayed(poll,2000);if(!compatible)perform("IDENTITY",0,0);if(graphVisible&&graphRunning){ui.removeCallbacks(graphPoll);ui.post(graphPoll);}}
    @Override protected void onPause(){active=false;ui.removeCallbacks(poll);ui.removeCallbacks(graphPoll);super.onPause();}
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
