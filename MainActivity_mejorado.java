package com.tc.app;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.webkit.MimeTypeMap;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.provider.DocumentsContract;
import android.content.pm.PackageManager;
import java.net.URLDecoder;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.RadialGradient;
import android.graphics.LinearGradient;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

public class MainActivity extends Activity {
    private int BG=Color.rgb(0,0,0), CARD=Color.rgb(23,23,23);
    private int GREEN=Color.rgb(0,213,151), MUTED=Color.rgb(150,153,153);
    private int FG=Color.WHITE;
    private float textScale=1f, uiScale=1f;
    private int accentColor=Color.rgb(0,213,151);
    private android.content.SharedPreferences prefs;
    private LinearLayout root, body;
    private ArrayList<File> currentFiles=new ArrayList<File>();
    private final HashSet<File> selectedFiles=new HashSet<File>();
    private final LinkedHashSet<String> selectedApps=new LinkedHashSet<String>();
    private final ArrayList<String> uninstallQueue=new ArrayList<String>();
    private int uninstallQueueIndex=0;
    private LinearLayout appSelectionContainer;
    private String appSelectionMode="";
    private static final int REQ_UNINSTALL_APP=912;
    private final Handler refreshHandler=new Handler(Looper.getMainLooper());
    private LinearLayout resultsContainer;
    private String resultsTitle="Archivos";
    private int onboardingPage=0;
    private boolean onboardingFromSettings=false;
    private boolean loadingActive=false;
    private static final int REQ_PICK_APK_FOLDER=79;
    private static final int REQ_INSTALL_APK=80;
    private static final int REQ_BACKGROUND_IMAGE=81;
    private final ArrayList<ApkEntry> folderApks=new ArrayList<ApkEntry>();
    private static class ApkEntry { Uri uri; String name; String label; android.graphics.drawable.Drawable icon; long size; ApkEntry(Uri u,String n,String l,android.graphics.drawable.Drawable d,long z){uri=u;name=n;label=l;icon=d;size=z;} }
    private final Runnable resultsRefreshTask=new Runnable(){
        public void run(){
            if(resultsContainer!=null && resultsContainer.getParent()!=null){
                boolean changed=false;
                for(int i=currentFiles.size()-1;i>=0;i--){
                    File f=currentFiles.get(i);
                    if(f==null || !f.exists() || !f.isFile()){
                        currentFiles.remove(i); changed=true;
                    }
                }
                if(changed)renderResultRows();
                refreshHandler.postDelayed(this,1000L);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs=getPreferences(MODE_PRIVATE);
        loadAppearance();

        // Mantener la app dentro del área segura del sistema.
        // Evita que la barra de estado y la navegación se dibujen encima del contenido.
        Window window = getWindow();
        window.clearFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN |
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        );
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(true);
        }
        // Quitar cualquier bandera que permita dibujar debajo de las barras.
        window.getDecorView().setSystemUiVisibility(0);
        window.setStatusBarColor(BG);
        window.setNavigationBarColor(BG);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        if(!prefs.getBoolean("tutorial_seen",false)){onboardingFromSettings=false;showOnboarding();}
        else if(!prefs.getBoolean("first_setup_done",false)) permissionWelcome();
        else home();
    }

    private interface Action { void run(); }
    private int dp(float v){return (int)(v*uiScale*getResources().getDisplayMetrics().density+0.5f);}
    private int textColor(){return FG;}
    private void loadAppearance(){
        int mode=prefs==null?0:prefs.getInt("theme_mode",0);
        boolean light=mode==1 || (mode==0 && (getResources().getConfiguration().uiMode & 0x30)==0x10);
        BG=light?Color.rgb(245,247,247):Color.rgb(0,0,0);
        CARD=light?Color.WHITE:Color.rgb(23,23,23);
        FG=light?Color.rgb(25,29,30):Color.WHITE;
        MUTED=light?Color.rgb(95,103,105):Color.rgb(150,153,153);
        accentColor=prefs==null?Color.rgb(0,213,151):prefs.getInt("accent_color",Color.rgb(0,213,151));
        GREEN=accentColor;
        int ts=prefs==null?1:prefs.getInt("text_size",1); textScale=ts==0?.88f:(ts==2?1.16f:1f);
        int us=prefs==null?1:prefs.getInt("ui_size",1); uiScale=us==0?.90f:(us==2?1.12f:1f);
    }
    private int lightStroke(){return FG==Color.WHITE?Color.rgb(35,45,47):Color.rgb(218,224,224);}
    private GradientDrawable shape(int color,int stroke,int radius){
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius));
        if(stroke!=0)d.setStroke(dp(1),stroke); return d;
    }
    private TextView txt(String s,int size,int color,boolean bold){
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size*textScale); t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL); if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD); return t;
    }
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));}
    private void click(View v,final Action a){v.setOnClickListener(new View.OnClickListener(){public void onClick(View x){a.run();}});}
    private void add(LinearLayout p,View v,int top){LinearLayout.LayoutParams q=lp(-1,-2);q.topMargin=dp(top);p.addView(v,q);}
    private LinearLayout card(){LinearLayout c=col();c.setPadding(dp(16),dp(15),dp(16),dp(15));c.setBackground(shape(CARD,Color.rgb(29,29,29),22));return c;}
    private String fmt(long n){double v=n;String[] u={"B","KB","MB","GB","TB"};int i=0;while(v>=1024&&i<4){v/=1024;i++;}return String.format(Locale.getDefault(),"%.1f %s",v,u[i]);}
    private void shell(String title){
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        refreshHandler.removeCallbacks(resultsRefreshTask);
        resultsContainer=null;
        root=col();applyBackgroundImage(root);
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);
        body=col();body.setPadding(dp(18),dp(14),dp(18),dp(20));sc.addView(body);
        root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
        applySystemBarsInsets();
        if(!"Inicio".equals(title)){
            LinearLayout header=row();
            header.setPadding(0,dp(18),0,dp(12));
            TextView back=txt("❮",30,textColor(),true);
            back.setGravity(Gravity.CENTER);
            header.addView(back,lp(48,54));
            click(back,new Action(){public void run(){home();}});
            TextView heading=txt(title,27,textColor(),true);
            LinearLayout.LayoutParams hp=lp(-1,-2);
            hp.leftMargin=dp(8);
            header.addView(heading,hp);
            click(heading,new Action(){public void run(){home();}});
            body.addView(header);
        }
        LinearLayout nav=row();nav.setBackground(shape(CARD,lightStroke(),26));
        String[] n={"⌂ Inicio","▥ Análisis","⚒ Herramientas","⚙ Ajustes"};
        for(int i=0;i<n.length;i++){final String s=n[i];TextView t=txt(s,12,((s.indexOf("Inicio")>=0 && "Inicio".equals(title)) || (s.indexOf("Ajustes")>=0 && "Ajustes".equals(title)) || (s.indexOf("Herramientas")>=0 && "Herramientas".equals(title)) || (s.indexOf("Análisis")>=0 && "Análisis".equals(title)))?GREEN:MUTED,true);t.setGravity(Gravity.CENTER);nav.addView(t,new LinearLayout.LayoutParams(0,dp(55),1));click(t,new Action(){public void run(){if(s.indexOf("Inicio")>=0)home();else if(s.indexOf("Análisis")>=0)analysis();else if(s.indexOf("Ajustes")>=0)settings();else tools();}});}
        root.addView(nav,lp(-1,58));root.setPadding(0,0,0,dp(7));
    }
    // Aplica manualmente los márgenes seguros del sistema. Esto cubre también
    // dispositivos Samsung donde el contenido puede quedar debajo de las barras.
    private void applySystemBarsInsets(){
        if(root==null)return;
        final int bottomExtra=dp(7);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener(){
            public WindowInsets onApplyWindowInsets(View view, WindowInsets insets){
                int left=insets.getSystemWindowInsetLeft();
                int top=insets.getSystemWindowInsetTop();
                int right=insets.getSystemWindowInsetRight();
                int bottom=insets.getSystemWindowInsetBottom();
                view.setPadding(left,top,right,bottom+bottomExtra);
                return insets.consumeSystemWindowInsets();
            }
        });
        root.requestApplyInsets();
    }

    private String iconFor(String title){
        if(title.toLowerCase(Locale.ROOT).contains("basura")||title.toLowerCase(Locale.ROOT).contains("limpiar"))return "♻";
        if(title.contains("APK")||title.contains("Instalador"))return "▣";
        if(title.contains("Apps"))return "▤";
        if(title.contains("grandes"))return "▥";
        if(title.contains("Duplicados"))return "⧉";
        if(title.contains("Información"))return "ⓘ";
        if(title.contains("Explorador"))return "▧";
        if(title.contains("Análisis"))return "◉";
        return "✦";
    }
    private String descFor(String title){
        if(title.toLowerCase(Locale.ROOT).contains("basura")||title.toLowerCase(Locale.ROOT).contains("limpiar"))return "Buscar archivos temporales y residuos";
        if(title.equals("Instalador APK"))return "Seleccionar e instalar una aplicación";
        if(title.equals("Apps instaladas"))return "Ver, revisar y desinstalar aplicaciones";
        if(title.equals("Archivos grandes"))return "Encontrar archivos que ocupan espacio";
        if(title.equals("Archivos APK")||title.equals("Instaladores APK"))return "Buscar APK guardados en el dispositivo";
        if(title.equals("Información"))return "Detalles del teléfono y almacenamiento";
        if(title.equals("Duplicados"))return "Detectar archivos repetidos";
        if(title.equals("Explorador"))return "Explorar archivos del dispositivo";
        return "Abrir herramienta y ver detalles";
    }
    private View optionTile(String icon,String title,String description,final Action a){
        LinearLayout tile=col();tile.setPadding(dp(13),dp(12),dp(13),dp(12));tile.setMinimumHeight(dp(76));
        tile.setBackground(shape(CARD,Color.rgb(27,27,27),22));
        LinearLayout top=row();TextView ic=txt(icon,19,GREEN,true);ic.setGravity(Gravity.CENTER);top.addView(ic,lp(27,28));
        TextView name=txt(title,14,textColor(),true);LinearLayout.LayoutParams np=lp(-1,-2);np.leftMargin=dp(7);top.addView(name,np);tile.addView(top);
        TextView sub=txt(description,10,Color.rgb(112,116,116),false);sub.setPadding(dp(34),dp(3),0,0);tile.addView(sub);
        click(tile,a);return tile;
    }
    private void addTileRow(String i1,String t1,String d1,final Action a1,String i2,String t2,String d2,final Action a2){
        LinearLayout r=row();r.setGravity(Gravity.TOP);
        r.addView(optionTile(i1,t1,d1,a1),new LinearLayout.LayoutParams(0,-2,1));
        View gap=new View(this);r.addView(gap,lp(9,1));
        r.addView(optionTile(i2,t2,d2,a2),new LinearLayout.LayoutParams(0,-2,1));add(body,r,9);
    }
    private void btn(String label,final Action a){
        LinearLayout tile=col();tile.setPadding(dp(14),dp(12),dp(14),dp(12));tile.setBackground(shape(CARD,Color.rgb(27,27,27),20));
        LinearLayout top=row();TextView ic=txt(iconFor(label),18,GREEN,true);top.addView(ic,lp(30,28));
        TextView name=txt(label,14,textColor(),true);top.addView(name,new LinearLayout.LayoutParams(0,-2,1));top.addView(txt("›",23,GREEN,true));tile.addView(top);
        TextView sub=txt(descFor(label),10,Color.rgb(112,116,116),false);sub.setPadding(dp(30),dp(2),0,0);tile.addView(sub);
        click(tile,a);add(body,tile,9);
    }
    // Presentación inicial: cuatro pantallas con ilustraciones dibujadas en Canvas.
    private void showOnboarding(){
        onboardingPage=0;
        renderOnboarding();
    }
    private void renderOnboarding(){
        final String[] titles={"Liberá espacio","Administrá tu almacenamiento","Administrá tus aplicaciones","Todo bajo control"};
        final String[] descriptions={
            "Encontrá archivos temporales y residuos que ocupan espacio innecesariamente.",
            "Explorá tus carpetas, identificá archivos grandes y encontrá elementos duplicados.",
            "Consultá las aplicaciones instaladas, gestioná APK y guardá copias de seguridad.",
            "Tené las herramientas de limpieza y mantenimiento de tu teléfono en un solo lugar."
        };
        final String[] symbols={"✧","▤","▣","✓"};
        final int page=onboardingPage;
        LinearLayout screen=col();
        screen.setBackgroundColor(BG);
        screen.setPadding(dp(22),dp(18),dp(22),dp(20));

        LinearLayout top=row();
        top.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        TextView skip=txt("Saltar",14,GREEN,true);skip.setGravity(Gravity.CENTER);
        top.addView(skip,lp(66,42));
        click(skip,new Action(){public void run(){finishOnboarding();}});
        screen.addView(top,lp(-1,42));

        FrameLayout artFrame=new FrameLayout(this);
        OnboardingArt art=new OnboardingArt(this,page);
        artFrame.addView(art,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,0,1.05f);
        ap.topMargin=dp(10);screen.addView(artFrame,ap);

        TextView counter=txt("0"+(page+1)+" / 04",11,MUTED,true);counter.setGravity(Gravity.CENTER);
        add(screen,counter,5);
        TextView title=txt(titles[page],25,textColor(),true);title.setGravity(Gravity.CENTER);
        add(screen,title,13);
        TextView desc=txt(descriptions[page],14,MUTED,false);desc.setGravity(Gravity.CENTER);
        desc.setPadding(dp(8),0,dp(8),0);add(screen,desc,10);

        LinearLayout dots=row();dots.setGravity(Gravity.CENTER);
        for(int i=0;i<4;i++){
            View dot=new View(this);dot.setBackground(shape(i==page?GREEN:Color.rgb(65,70,70),0,20));
            LinearLayout.LayoutParams dlp=lp(i==page?24:7,7);dlp.leftMargin=dp(4);dlp.rightMargin=dp(4);dots.addView(dot,dlp);
        }
        add(screen,dots,22);

        LinearLayout actions=row();actions.setGravity(Gravity.CENTER_VERTICAL);
        TextView back=txt("‹",30,page==0?MUTED:GREEN,true);back.setGravity(Gravity.CENTER);
        actions.addView(back,lp(54,52));
        click(back,new Action(){public void run(){if(onboardingPage>0){onboardingPage--;renderOnboarding();}}});
        View spacer=new View(this);actions.addView(spacer,new LinearLayout.LayoutParams(0,1,1));
        TextView next=txt(page==3?"Comenzar  ›":"Siguiente  ›",15,BG,true);
        next.setGravity(Gravity.CENTER);next.setBackground(shape(GREEN,0,18));
        actions.addView(next,lp(160,50));
        click(next,new Action(){public void run(){if(onboardingPage<3){onboardingPage++;renderOnboarding();}else finishOnboarding();}});
        add(screen,actions,18);

        // Deslizar a la derecha avanza; a la izquierda vuelve.
        final float[] downX={0},downY={0};
        screen.setOnTouchListener(new View.OnTouchListener(){
            public boolean onTouch(View v,MotionEvent e){
                if(e.getAction()==MotionEvent.ACTION_DOWN){downX[0]=e.getX();downY[0]=e.getY();return true;}
                if(e.getAction()==MotionEvent.ACTION_UP){float dx=e.getX()-downX[0],dy=e.getY()-downY[0];
                    if(Math.abs(dx)>dp(55)&&Math.abs(dx)>Math.abs(dy)){if(dx<0&&onboardingPage<3)onboardingPage++;else if(dx>0&&onboardingPage>0)onboardingPage--;renderOnboarding();}return true;}
                return true;
            }
        });
        setContentView(screen);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
    }
    private void finishOnboarding(){
        prefs.edit().putBoolean("tutorial_seen",true).apply();
        if(onboardingFromSettings){onboardingFromSettings=false;settings();}
        else if(!prefs.getBoolean("first_setup_done",false))permissionWelcome();
        else home();
    }
    private class OnboardingArt extends View{
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final int page;
        OnboardingArt(Context c,int p){super(c);page=p;setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight(),cx=w/2f,cy=h/2f;
            paint.setStyle(Paint.Style.FILL);paint.setColor(Color.rgb(0,35,27));c.drawCircle(cx,cy,Math.min(w,h)*.39f,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));paint.setColor(GREEN);c.drawCircle(cx,cy,Math.min(w,h)*.34f,paint);
            paint.setStyle(Paint.Style.FILL);paint.setColor(GREEN);
            if(page==0){
                c.drawRoundRect(cx-dp(54),cy-dp(70),cx+dp(54),cy+dp(70),dp(18),dp(18),paint);
                paint.setColor(Color.rgb(0,35,27));c.drawRoundRect(cx-dp(43),cy-dp(56),cx+dp(43),cy+dp(56),dp(12),dp(12),paint);
                paint.setColor(GREEN);c.drawCircle(cx,cy-dp(13),dp(25),paint);paint.setColor(Color.BLACK);paint.setTextSize(dp(30));paint.setTextAlign(Paint.Align.CENTER);c.drawText("✓",cx,cy-dp(3),paint);
                paint.setColor(GREEN);c.drawRoundRect(cx-dp(30),cy+dp(28),cx+dp(30),cy+dp(34),dp(3),dp(3),paint);
            }else if(page==1){
                for(int i=0;i<3;i++){float x=cx-dp(60)+i*dp(45);paint.setColor(i==1?GREEN:Color.rgb(0,110,82));c.drawRoundRect(x,cy-dp(44),x+dp(34),cy+dp(44),dp(8),dp(8),paint);paint.setColor(Color.BLACK);c.drawRect(x+dp(8),cy-dp(26),x+dp(26),cy-dp(23),paint);c.drawRect(x+dp(8),cy-dp(12),x+dp(26),cy-dp(9),paint);}
            }else if(page==2){
                for(int i=0;i<4;i++){float x=cx-dp(48)+(i%2)*dp(58),y=cy-dp(48)+(i/2)*dp(58);paint.setColor(i==0?GREEN:Color.rgb(0,110,82));c.drawRoundRect(x,y,x+dp(42),y+dp(42),dp(10),dp(10),paint);paint.setColor(Color.BLACK);c.drawCircle(x+dp(21),y+dp(21),dp(9),paint);}
            }else{
                paint.setColor(GREEN);c.drawCircle(cx,cy,dp(58),paint);paint.setColor(Color.BLACK);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(8));Path path=new Path();path.moveTo(cx-dp(28),cy);path.lineTo(cx-dp(8),cy+dp(22));path.lineTo(cx+dp(34),cy-dp(27));c.drawPath(path,paint);
            }
            paint.setStyle(Paint.Style.FILL);paint.setColor(GREEN);c.drawCircle(cx-dp(100),cy-dp(80),dp(5),paint);c.drawCircle(cx+dp(105),cy+dp(75),dp(7),paint);
        }
    }

    private void permissionWelcome(){
        shell("Configuración inicial");
        add(body,txt("Bienvenido",22,textColor(),true),18);
        add(body,txt("Para analizar archivos y administrar APK, Android necesita que autorices el acceso al almacenamiento. Las notificaciones se pedirán solo si están disponibles y la aplicación las necesita.",14,MUTED,false),12);
        btn("Conceder acceso al almacenamiento",new Action(){public void run(){requestAccess();}});
        btn("Continuar",new Action(){public void run(){getPreferences(MODE_PRIVATE).edit().putBoolean("first_setup_done",true).apply();home();}});
    }


    private boolean hasAccess(){
        if(Build.VERSION.SDK_INT>=30)return Environment.isExternalStorageManager();
        return true;
    }
    private void requestAccess(){
        if(Build.VERSION.SDK_INT>=30&&!Environment.isExternalStorageManager()){
            try{Intent i=new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+getPackageName()));startActivity(i);}
            catch(Exception e){startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));}
        }else Toast.makeText(this,"Acceso a archivos concedido",Toast.LENGTH_SHORT).show();
    }
    protected void onResume(){super.onResume();}

    private void home(){
        shell("Inicio");
        File f=Environment.getExternalStorageDirectory();
        final long total=f.getTotalSpace(), free=f.getUsableSpace(), used=total-free;
        LinearLayout hero=col();hero.setGravity(Gravity.CENTER);hero.setPadding(dp(8),dp(2),dp(8),dp(2));
        OrbView orb=new OrbView(this,fmt(used),"EN USO",total>0?(float)used/(float)total:0f);
        hero.addView(orb,lp(-1,245));add(body,hero,0);
        LinearLayout storage=card();
        storage.addView(txt("ALMACENAMIENTO DEL TELÉFONO",11,MUTED,true));
        LinearLayout metrics=row();
        addStorageMetric(metrics,"TOTAL",fmt(total));
        addStorageMetric(metrics,"EN USO",fmt(used));
        addStorageMetric(metrics,"DISPONIBLE",fmt(free));
        storage.addView(metrics);add(body,storage,5);
        addTileRow("♻","Limpiador basura","Eliminar archivos temporales",new Action(){public void run(){open("Limpiador basura");}},
                   "▣","Instalador APK","Instalar aplicaciones APK",new Action(){public void run(){open("Instalador APK");}});
        addTileRow("▤","Apps instaladas","Administrar aplicaciones",new Action(){public void run(){open("Apps instaladas");}},
                   "▥","Archivos grandes","Encontrar archivos pesados",new Action(){public void run(){open("Archivos grandes");}});
        addTileRow("▧","Archivos APK","Buscar instaladores guardados",new Action(){public void run(){open("Archivos APK");}},
                   "ⓘ","Información","Detalles del dispositivo",new Action(){public void run(){open("Información");}});
        btn("Optimización",new Action(){public void run(){optimization();}});

        if(!hasAccess()){
            btn("Activar acceso a archivos",new Action(){public void run(){requestAccess();}});
            add(body,txt("Para analizar y eliminar los archivos que selecciones, Android requiere habilitar el acceso correspondiente.",11,MUTED,false),8);
        }
    }

    private void addStorageMetric(LinearLayout parent,String label,String value){
        LinearLayout item=col();
        item.setPadding(dp(5),dp(8),dp(5),dp(2));
        item.addView(txt(label,9,MUTED,true));
        item.addView(txt(value,12,GREEN,true));
        parent.addView(item,new LinearLayout.LayoutParams(0,-2,1));
    }

    private class OrbView extends View {
        private Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private String amount, caption;
        private float rotation=0f;
        private float dragY=0f, dragX=0f;
        private float lastTouchX=0f, lastTouchY=0f;
        private float usageRatio=0f;
        private long lastFrame=0L;
        private int orbColor=accentColor;

        OrbView(Context c,String a,String cap,float ratio){
            super(c);
            amount=a;
            caption=cap;
            usageRatio=Math.max(0f,Math.min(1f,ratio));
            setLayerType(View.LAYER_TYPE_SOFTWARE,null);
            setOnTouchListener(new View.OnTouchListener(){
                public boolean onTouch(View v,android.view.MotionEvent event){
                    if(event.getAction()==android.view.MotionEvent.ACTION_DOWN){
                        lastTouchX=event.getX();lastTouchY=event.getY();return true;
                    }
                    if(event.getAction()==android.view.MotionEvent.ACTION_MOVE){
                        float dx=event.getX()-lastTouchX;
                        float dy=event.getY()-lastTouchY;
                        dragY+=dx*0.012f;dragX+=dy*0.010f;
                        lastTouchX=event.getX();lastTouchY=event.getY();
                        invalidate();return true;
                    }
                    if(event.getAction()==android.view.MotionEvent.ACTION_UP || event.getAction()==android.view.MotionEvent.ACTION_CANCEL){
                        performClick();return true;
                    }
                    return true;
                }
            });
        }

        @Override public boolean performClick(){super.performClick();return true;}

        private int colorForUsage(){
            // El color siempre representa el estado real del almacenamiento:
            // verde = espacio libre, amarillo/naranja = uso elevado, rojo = casi lleno.
            float hue=120f*(1f-usageRatio);
            float saturation=0.88f;
            float value=(FG==Color.WHITE)?1.0f:0.88f;
            return Color.HSVToColor(new float[]{hue,saturation,value});
        }

        @Override protected void onAttachedToWindow(){
            super.onAttachedToWindow();
            lastFrame=System.nanoTime();
            postInvalidateOnAnimation();
        }

        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            float cx=getWidth()/2f, cy=getHeight()/2f;
            float radius=dp(91);

            long now=System.nanoTime();
            float dt=lastFrame==0L?0.016f:(now-lastFrame)/1000000000f;
            lastFrame=now;
            if(dt>0.05f)dt=0.05f;
            rotation+=dt*0.72f;
            float spin=rotation+dragY;
            float tiltBase=dragX;
            orbColor=colorForUsage();
            int glow=Color.argb(105,Color.red(orbColor),Color.green(orbColor),Color.blue(orbColor));
            int soft=Color.argb(32,Color.red(orbColor),Color.green(orbColor),Color.blue(orbColor));
            int[] glowColors={glow,soft,Color.TRANSPARENT};

            // Halo que cambia de verde a rojo según el espacio ocupado.
            paint.setShader(new RadialGradient(cx,cy,radius*1.72f,
                glowColors,null,Shader.TileMode.CLAMP));
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx,cy,radius*1.72f,paint);
            paint.setShader(null);

            // Cada variante cambia la geometría, nunca el color de estado.
            int style=prefs==null?0:prefs.getInt("orb_style",0);
            int ringCount=style==0?30:(style==1?18:(style==2?42:24));
            for(int ring=0;ring<ringCount;ring++){
                Path path=new Path();
                float phase=spin*(ring%2==0?1.0f:-0.78f)+ring*0.19f;
                float tilt=tiltBase+(float)Math.sin(spin*0.48f+ring*0.31f)*0.62f;
                float depth=(ring-14.5f)/14.5f;
                for(int step=0;step<=220;step++){
                    double a=(Math.PI*2*step)/220.0;
                    float wave;
                    if(style==1){ // anillos concéntricos limpios
                        wave=(float)(Math.sin(a*2+phase)*dp(2.2f));
                    }else if(style==2){ // trama geométrica facetada
                        wave=(float)(Math.sin(a*6+phase)*dp(5)+Math.cos(a*3-phase)*dp(2));
                    }else if(style==3){ // bandas longitudinales suaves
                        wave=(float)(Math.sin(a*2+phase)*dp(3)+Math.cos(a*4+phase)*dp(1.5f));
                    }else{
                        wave=(float)(Math.sin(a*3+phase)*dp(6)+Math.cos(a*5-phase*0.72f)*dp(4)+Math.sin(a*7+spin*1.3f+ring)*dp(1.8f));
                    }
                    float rr=radius+wave;
                    float px=(float)Math.cos(a)*rr;
                    float py=(float)Math.sin(a)*rr*0.91f;

                    // Rotación alrededor del eje vertical y ligera inclinación.
                    float x=(float)(px*Math.cos(spin+depth*0.55f)
                        - py*Math.sin(spin+depth*0.55f)*0.24f);
                    float y=(float)(py*Math.cos(tilt)
                        + px*Math.sin(tilt)*0.20f);
                    float perspective=0.82f+0.18f*(float)Math.cos(a+phase);
                    x*=perspective;
                    y*=perspective;

                    if(step==0)path.moveTo(cx+x,cy+y);
                    else path.lineTo(cx+x,cy+y);
                }
                path.close();
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(dp(ring%5==0?1.35f:0.72f));
                int alpha=(int)(42+35*(0.5+0.5*Math.sin(spin*1.4f+ring*0.4f)));
                paint.setColor(Color.argb(alpha,Color.red(orbColor),Color.green(orbColor),Color.blue(orbColor)));
                canvas.drawPath(path,paint);
            }

            // Destellos pequeños que acompañan el giro.
            paint.setStyle(Paint.Style.FILL);
            for(int i=0;i<12;i++){
                double a=spin*1.2+i*Math.PI*2/12.0;
                float x=cx+(float)Math.cos(a)*radius*1.04f;
                float y=cy+(float)Math.sin(a*1.08)*radius*0.91f;
                paint.setColor(Color.argb(115,Color.red(orbColor),Color.green(orbColor),Color.blue(orbColor)));
                canvas.drawCircle(x,y,dp(i%3==0?1.8f:1.0f),paint);
            }

            // Detalles característicos para distinguir las variantes visuales.
            if(style==1){
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1));
                paint.setColor(Color.argb(105,Color.red(orbColor),Color.green(orbColor),Color.blue(orbColor)));
                for(int k=1;k<=4;k++)canvas.drawCircle(cx,cy,radius*k/4f,paint);
                paint.setStyle(Paint.Style.FILL);
            }else if(style==2){
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1));
                paint.setColor(Color.argb(90,Color.red(orbColor),Color.green(orbColor),Color.blue(orbColor)));
                for(int k=0;k<12;k++){double a=k*Math.PI/6+spin*0.15;canvas.drawLine(cx,cy,cx+(float)Math.cos(a)*radius,cy+(float)Math.sin(a)*radius,paint);}
                paint.setStyle(Paint.Style.FILL);
            }else if(style==3){
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1.1f));
                paint.setColor(Color.argb(105,Color.red(orbColor),Color.green(orbColor),Color.blue(orbColor)));
                for(int k=-2;k<=2;k++){float x=cx+k*radius*0.28f;canvas.drawOval(x-radius*0.18f,cy-radius,x+radius*0.18f,cy+radius*0.91f,paint);}
                paint.setStyle(Paint.Style.FILL);
            }

            // Lectura centrada, siempre nítida y sin girar.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(textColor());
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create(Typeface.DEFAULT,Typeface.BOLD));
            paint.setTextSize(dp(28));
            canvas.drawText(amount,cx,cy+dp(5),paint);
            paint.setTextSize(dp(11));
            paint.setTypeface(Typeface.DEFAULT);
            paint.setColor(orbColor);
            canvas.drawText(caption,cx,cy+dp(25),paint);

            if(isShown())postInvalidateOnAnimation();
        }
    }
    private void chooseBackgroundImage(){
        try{
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("image/*");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(i,REQ_BACKGROUND_IMAGE);
        }catch(Exception e){Toast.makeText(this,"No se pudo abrir el selector de imágenes",Toast.LENGTH_SHORT).show();}
    }
    private void applyBackgroundImage(LinearLayout target){
        target.setBackgroundColor(BG);
        if(prefs==null)return;
        String value=prefs.getString("background_image",null);if(value==null)return;
        InputStream in=null;
        try{
            Uri uri=Uri.parse(value);in=getContentResolver().openInputStream(uri);
            BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=2;
            Bitmap bitmap=BitmapFactory.decodeStream(in,null,options);
            if(bitmap!=null){BitmapDrawable drawable=new BitmapDrawable(getResources(),bitmap);drawable.setGravity(Gravity.FILL);target.setBackground(drawable);}
        }catch(Exception e){prefs.edit().remove("background_image").apply();}
        finally{if(in!=null)try{in.close();}catch(Exception ignored){}}
    }

    private void settings(){
        shell("Ajustes");
        add(body,txt("PERSONALIZACIÓN",11,MUTED,true),8);
        btn("Apariencia · tema",new Action(){public void run(){chooseTheme();}});
        btn("Color · paleta personalizada",new Action(){public void run(){chooseAccent();}});
        btn("Tamaño del texto",new Action(){public void run(){chooseSize("text_size","Tamaño del texto");}});
        btn("Tamaño de la interfaz",new Action(){public void run(){chooseSize("ui_size","Tamaño de la interfaz");}});
        btn("Diseño de la esfera",new Action(){public void run(){chooseOrb();}});
        btn("Imagen de fondo",new Action(){public void run(){chooseBackgroundImage();}});
        btn("Ver instrucciones de inicio",new Action(){public void run(){onboardingFromSettings=true;showOnboarding();}});
        btn("Quitar imagen de fondo",new Action(){public void run(){prefs.edit().remove("background_image").apply();home();}});
        add(body,txt("APLICACIÓN",11,MUTED,true),18);
        btn("Notificaciones",new Action(){public void run(){chooseNotifications();}});
        add(body,txt("El color de la esfera cambia automáticamente según el espacio utilizado. Las variantes modifican únicamente su forma y diseño.",11,MUTED,false),15);
    }
    private void restartScreen(){loadAppearance();settings();}
    private void chooseTheme(){
        final String[] a={"Predeterminado del sistema","Claro","Oscuro"};
        new AlertDialog.Builder(this).setTitle("Tema de la aplicación").setSingleChoiceItems(a,prefs.getInt("theme_mode",0),new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int which){prefs.edit().putInt("theme_mode",which).apply();d.dismiss();restartScreen();}}).setNegativeButton("Cancelar",null).show();
    }
    private void chooseAccent(){
        final String[] names={"Verde original","Azul","Violeta","Naranja","Rosa","Turquesa","Elegir color"};
        final int[] colors={Color.rgb(0,213,151),Color.rgb(55,145,255),Color.rgb(160,100,255),Color.rgb(255,145,45),Color.rgb(255,90,160),Color.rgb(0,190,190)};
        new AlertDialog.Builder(this).setTitle("Paleta de color").setItems(names,new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int which){if(which<colors.length){prefs.edit().putInt("accent_color",colors[which]).apply();restartScreen();}else colorPicker();}}).show();
    }
    private void colorPicker(){
        final LinearLayout box=col();box.setPadding(dp(18),dp(12),dp(18),dp(8));
        final View preview=new View(this);preview.setBackground(shape(accentColor,Color.WHITE,18));box.addView(preview,lp(-1,54));
        final SeekBar hue=new SeekBar(this);hue.setMax(359);float[] hsv=new float[3];Color.colorToHSV(accentColor,hsv);hue.setProgress((int)hsv[0]);add(box,txt("Tonalidad",12,MUTED,true),8);box.addView(hue);
        add(box,txt("Elegí el color en el cuadro",12,MUTED,true),8);
        final float[] sv={hsv[1],hsv[2]};
        final int[] c={accentColor};
        final View square=new View(this){
            private Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            protected void onDraw(Canvas canvas){super.onDraw(canvas);float w=getWidth(),h=getHeight();float[] hh={hue.getProgress(),1f,1f};int pure=Color.HSVToColor(hh);
                p.setShader(new LinearGradient(0,0,w,0,Color.WHITE,pure,Shader.TileMode.CLAMP));canvas.drawRect(0,0,w,h,p);
                p.setShader(new LinearGradient(0,0,0,h,Color.TRANSPARENT,Color.BLACK,Shader.TileMode.CLAMP));canvas.drawRect(0,0,w,h,p);p.setShader(null);
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(Color.WHITE);canvas.drawCircle(sv[0]*w,(1f-sv[1])*h,dp(8),p);p.setStyle(Paint.Style.FILL);
            }
        };
        box.addView(square,lp(-1,190));
        square.setOnTouchListener(new View.OnTouchListener(){public boolean onTouch(View v,android.view.MotionEvent e){if(e.getAction()==MotionEvent.ACTION_DOWN||e.getAction()==MotionEvent.ACTION_MOVE){sv[0]=Math.max(0f,Math.min(1f,e.getX()/Math.max(1,v.getWidth())));sv[1]=1f-Math.max(0f,Math.min(1f,e.getY()/Math.max(1,v.getHeight())));float[] h={hue.getProgress(),sv[0],sv[1]};c[0]=Color.HSVToColor(h);preview.setBackground(shape(c[0],Color.WHITE,18));square.invalidate();return true;}return e.getAction()==MotionEvent.ACTION_UP;}});
        SeekBar.OnSeekBarChangeListener listener=new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int p,boolean u){float[] h={hue.getProgress(),sv[0],sv[1]};c[0]=Color.HSVToColor(h);preview.setBackground(shape(c[0],Color.WHITE,18));square.invalidate();}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}};
        hue.setOnSeekBarChangeListener(listener);
        new AlertDialog.Builder(this).setTitle("Color personalizado").setView(box).setNegativeButton("Cancelar",null).setPositiveButton("Aplicar",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int w){prefs.edit().putInt("accent_color",c[0]).apply();restartScreen();}}).show();
    }
    private void chooseSize(final String key,String title){final String[] a={"Pequeño","Mediano","Grande"};new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(a,prefs.getInt(key,1),new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int w){prefs.edit().putInt(key,w).apply();d.dismiss();restartScreen();}}).setNegativeButton("Cancelar",null).show();}
    private void chooseOrb(){final String[] a={"Orgánica (actual)","Anillos concéntricos","Geométrica facetada","Bandas longitudinales"};new AlertDialog.Builder(this).setTitle("Diseño de la esfera").setSingleChoiceItems(a,prefs.getInt("orb_style",0),new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int w){prefs.edit().putInt("orb_style",w).apply();d.dismiss();home();}}).setNegativeButton("Cancelar",null).show();}
    private void chooseNotifications(){final CheckBox cb=new CheckBox(this);cb.setText("Permitir notificaciones de Tutos Criss Cleaner");cb.setTextColor(textColor());cb.setChecked(prefs.getBoolean("notifications_enabled",true));new AlertDialog.Builder(this).setTitle("Notificaciones").setView(cb).setPositiveButton("Guardar",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int w){prefs.edit().putBoolean("notifications_enabled",cb.isChecked()).apply();Toast.makeText(MainActivity.this,cb.isChecked()?"Notificaciones permitidas":"Notificaciones desactivadas",Toast.LENGTH_SHORT).show();}}).setNegativeButton("Cancelar",null).show();}


    // Centro de optimización simplificado: solo dos funciones principales.
    private void optimization(){
        shell("Optimización");
        add(body,txt("Herramientas de mantenimiento",13,MUTED,false),8);
        btn("Eliminar caché de aplicaciones",new Action(){public void run(){cacheManager();}});
        btn("Optimización de batería",new Action(){public void run(){batteryManager();}});
        btn("Aplicaciones en segundo plano",new Action(){public void run(){backgroundManager();}});
    }

    private class FanLoadingView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private long last=0L,start=0L;
        private float angle=0f,speed=0.35f;
        FanLoadingView(Context c){super(c);setLayerType(View.LAYER_TYPE_HARDWARE,null);}
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();last=SystemClock.uptimeMillis();start=last;postInvalidateOnAnimation();}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            long now=SystemClock.uptimeMillis();
            float dt=Math.min(.05f,(now-last)/1000f);last=now;
            float elapsed=(now-start)/1000f;
            float target=elapsed<1.5f?1.0f:(elapsed<3.0f?3.8f:6.8f);
            speed+=(target-speed)*Math.min(1f,dt*1.5f);
            angle+=speed*dt;
            float cx=getWidth()/2f,cy=getHeight()/2f,r=Math.min(getWidth(),getHeight())*.22f;
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(3));p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Color.rgb(38,52,47));c.drawCircle(cx,cy,r,p);
            p.setColor(accentColor);c.drawArc(cx-r,cy-r,cx+r,cy+r,(float)Math.toDegrees(angle),245,false,p);
            p.setStyle(Paint.Style.FILL);
            for(int i=0;i<7;i++){
                c.save();c.rotate((float)Math.toDegrees(angle)+i*360f/7f,cx,cy);
                p.setColor(i==0?Color.WHITE:accentColor);
                c.drawRoundRect(cx-dp(2),cy-r+dp(7),cx+dp(2),cy-r+dp(31),dp(2),dp(2),p);
                c.restore();
            }
            p.setColor(accentColor);c.drawCircle(cx,cy,dp(5),p);
            if(isShown())postInvalidateOnAnimation();
        }
    }

    private void runDeviceOptimization(){cacheManager();}

    private long clearDirectoryContents(File dir){
        long freed=0;if(dir==null||!dir.exists()||!dir.isDirectory())return 0;
        File[] children=dir.listFiles();if(children==null)return 0;
        for(File f:children){if(f.isDirectory())freed+=clearDirectoryContents(f);long size=f.isFile()?f.length():0;if(f.delete())freed+=size;}
        return freed;
    }

    private long deleteOldTemporaryFiles(File dir,long cutoff,int depth){
        if(dir==null||!dir.exists()||depth>10)return 0;
        String path=dir.getAbsolutePath();String low=path.toLowerCase(Locale.ROOT);
        if(depth>0&&(low.contains("/dcim")||low.contains("/pictures")||low.contains("/movies")||low.contains("/music")||low.contains("/documents")||low.contains("/android")))return 0;
        File[] files=dir.listFiles();if(files==null)return 0;long deleted=0;
        for(File f:files){if(f.isDirectory()){deleted+=deleteOldTemporaryFiles(f,cutoff,depth+1);continue;}String n=f.getName().toLowerCase(Locale.ROOT);boolean temp=n.endsWith(".tmp")||n.endsWith(".temp");if(temp&&f.lastModified()>0&&f.lastModified()<cutoff){long len=f.length();if(f.delete())deleted+=len;}}
        return deleted;
    }

    private ArrayList<ApplicationInfo> userApplications(){
        ArrayList<ApplicationInfo> list=new ArrayList<ApplicationInfo>();
        try{
            List<ApplicationInfo> all=getPackageManager().getInstalledApplications(PackageManager.GET_META_DATA);
            for(ApplicationInfo a:all){
                boolean system=(a.flags&ApplicationInfo.FLAG_SYSTEM)!=0;
                boolean updated=(a.flags&ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)!=0;
                if(!system||updated)list.add(a);
            }
            Collections.sort(list,new Comparator<ApplicationInfo>(){public int compare(ApplicationInfo a,ApplicationInfo b){return getPackageManager().getApplicationLabel(a).toString().compareToIgnoreCase(getPackageManager().getApplicationLabel(b).toString());}});
        }catch(Exception e){}
        return list;
    }

    private void cacheManager(){showAppSelection("cache");}
    private void uninstallManager(){showAppSelection("uninstall");}

    private boolean hasUsageAccess(){
        try{android.app.AppOpsManager ops=(android.app.AppOpsManager)getSystemService(APP_OPS_SERVICE);
            return ops.checkOpNoThrow("android:get_usage_stats",android.os.Process.myUid(),getPackageName())==android.app.AppOpsManager.MODE_ALLOWED;
        }catch(Exception e){return false;}
    }
    private android.app.usage.StorageStats readStorageStats(String pkg){
        if(Build.VERSION.SDK_INT<26||!hasUsageAccess())return null;
        try{android.app.usage.StorageStatsManager sm=(android.app.usage.StorageStatsManager)getSystemService(STORAGE_STATS_SERVICE);
            return sm.queryStatsForPackage(sm.getUuidForPath(Environment.getDataDirectory()),pkg,android.os.Process.myUserHandle());
        }catch(Exception e){return null;}
    }
    private void showAppSelection(final String mode){
        if(loadingActive)return;appSelectionMode=mode;selectedApps.clear();
        final String title="cache".equals(mode)?"Limpiar caché":"Desinstalar aplicaciones";
        showLoadingScreen(title,"Consultando aplicaciones y almacenamiento…");
        new Thread(new Runnable(){public void run(){
            final ArrayList<ApplicationInfo> apps=userApplications();
            final HashMap<String,Long> sizes=new HashMap<String,Long>();
            for(ApplicationInfo app:apps){android.app.usage.StorageStats st=readStorageStats(app.packageName);
                long n=st==null?-1L:("cache".equals(mode)?st.getCacheBytes():st.getAppBytes()+st.getDataBytes()+st.getCacheBytes());
                sizes.put(app.packageName,n);
            }
            runOnUiThread(new Runnable(){public void run(){
                finishLoading();shell(title);
                if(!hasUsageAccess()){
                    add(body,txt("Para consultar los tamaños reales, habilitá el acceso de uso de Android. No se borrarán datos personales.",13,MUTED,false),8);
                    btn("Conceder acceso de uso",new Action(){public void run(){try{startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));}catch(Exception e){startActivity(new Intent(Settings.ACTION_SETTINGS));}}});
                    btn("Volver a intentar",new Action(){public void run(){showAppSelection(mode);}});return;
                }
                appSelectionContainer=col();add(body,appSelectionContainer,8);renderAppSelection(apps,sizes,mode);
            }});
        }}).start();
    }
    private void renderAppSelection(final ArrayList<ApplicationInfo> apps,final HashMap<String,Long> sizes,final String mode){
        appSelectionContainer.removeAllViews();final PackageManager pm=getPackageManager();
        LinearLayout controls=row();TextView all=txt("Seleccionar todo",13,GREEN,true),none=txt("Deseleccionar",13,MUTED,true);
        controls.addView(all,new LinearLayout.LayoutParams(0,dp(44),1));controls.addView(none,new LinearLayout.LayoutParams(0,dp(44),1));add(appSelectionContainer,controls,0);
        final TextView summary=txt("",13,textColor(),true);add(appSelectionContainer,summary,4);
        final Runnable update=new Runnable(){public void run(){long total=0;int unknown=0;for(String p:selectedApps){Long n=sizes.get(p);if(n==null||n<0)unknown++;else total+=n;}
            summary.setText("Seleccionadas: "+selectedApps.size()+" • "+fmt(total)+(unknown>0?" • "+unknown+" tamaños no disponibles":"")+(mode.equals("cache")?" de caché":" ocupados"));}};
        click(all,new Action(){public void run(){selectedApps.clear();for(ApplicationInfo a:apps)selectedApps.add(a.packageName);renderAppSelection(apps,sizes,mode);}});
        click(none,new Action(){public void run(){selectedApps.clear();renderAppSelection(apps,sizes,mode);}});
        update.run();
        if(mode.equals("uninstall")){
            btnIn(appSelectionContainer,"DESINSTALAR SELECCIONADAS",new Action(){public void run(){
                if(selectedApps.isEmpty()){Toast.makeText(MainActivity.this,"Seleccioná aplicaciones.",Toast.LENGTH_SHORT).show();return;}
                new AlertDialog.Builder(MainActivity.this).setTitle("Confirmar desinstalación").setMessage("Se solicitará la desinstalación de "+selectedApps.size()+" aplicaciones. Android pedirá confirmación individual para cada una.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Continuar",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int w){uninstallQueue.clear();uninstallQueue.addAll(selectedApps);uninstallQueueIndex=0;launchNextUninstall();}}).show();
            }});
        }else{
            btnIn(appSelectionContainer,"ADMINISTRAR CACHÉ SELECCIONADA",new Action(){public void run(){
                if(selectedApps.isEmpty()){Toast.makeText(MainActivity.this,"Seleccioná aplicaciones.",Toast.LENGTH_SHORT).show();return;}
                final String pkg=selectedApps.iterator().next();
                new AlertDialog.Builder(MainActivity.this).setTitle("Límite de Android").setMessage("Android permite consultar el tamaño de caché, pero no ofrece una API pública para que una app común borre selectivamente la caché privada de otra. Se abrirá el almacenamiento de la primera seleccionada para que elijas Borrar caché, nunca Borrar datos.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Abrir almacenamiento",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int w){openAppStorageSettings(pkg);}}).show();
            }});
        }
        for(final ApplicationInfo app:apps){
            LinearLayout item=row();item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(9),dp(9),dp(9),dp(9));item.setBackground(shape(CARD,lightStroke(),16));
            CheckBox cb=new CheckBox(this);cb.setButtonTintList(android.content.res.ColorStateList.valueOf(accentColor));cb.setChecked(selectedApps.contains(app.packageName));item.addView(cb,lp(42,50));
            ImageView icon=new ImageView(this);try{icon.setImageDrawable(pm.getApplicationIcon(app));}catch(Exception ignored){}icon.setScaleType(ImageView.ScaleType.FIT_CENTER);item.addView(icon,lp(42,42));
            LinearLayout info=col();info.setPadding(dp(10),0,0,0);info.addView(txt(pm.getApplicationLabel(app).toString(),14,textColor(),true));info.addView(txt(app.packageName,10,MUTED,false));
            Long n=sizes.get(app.packageName);info.addView(txt(n==null||n<0?"Tamaño no disponible":fmt(n)+(mode.equals("cache")?" de caché":" ocupados"),12,GREEN,true));
            item.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener(){public void onCheckedChanged(CompoundButton b,boolean checked){if(checked)selectedApps.add(app.packageName);else selectedApps.remove(app.packageName);update.run();}});
            click(item,new Action(){public void run(){cb.setChecked(!cb.isChecked());}});add(appSelectionContainer,item,6);
        }
    }
    private void openAppStorageSettings(String pkg){try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+pkg)));}catch(Exception e){Toast.makeText(this,"No se pudo abrir almacenamiento.",Toast.LENGTH_SHORT).show();}}
    private void launchNextUninstall(){
        while(uninstallQueueIndex<uninstallQueue.size()){
            String pkg=uninstallQueue.get(uninstallQueueIndex++);
            try{getPackageManager().getApplicationInfo(pkg,0);Intent i=new Intent(Intent.ACTION_UNINSTALL_PACKAGE,Uri.parse("package:"+pkg));i.putExtra(Intent.EXTRA_RETURN_RESULT,true);startActivityForResult(i,REQ_UNINSTALL_APP);return;}
            catch(PackageManager.NameNotFoundException gone){selectedApps.remove(pkg);}
            catch(Exception e){Toast.makeText(this,"No se pudo solicitar la desinstalación: "+pkg,Toast.LENGTH_LONG).show();return;}
        }
        selectedApps.clear();uninstallQueue.clear();uninstallQueueIndex=0;Toast.makeText(this,"Finalizaron las solicitudes de desinstalación.",Toast.LENGTH_LONG).show();showAppSelection("uninstall");
    }
    private void backgroundManager(){inactiveApps();}

    private void inactiveApps(){
        if(Build.VERSION.SDK_INT<21){
            shell("Aplicaciones inactivas");add(body,txt("Esta función requiere Android 5.0 o posterior.",13,MUTED,false),8);return;
        }
        boolean allowed=false;
        try{
            android.app.AppOpsManager ops=(android.app.AppOpsManager)getSystemService(APP_OPS_SERVICE);
            int mode=ops.checkOpNoThrow("android:get_usage_stats",android.os.Process.myUid(),getPackageName());
            allowed=mode==android.app.AppOpsManager.MODE_ALLOWED;
        }catch(Exception e){}
        if(!allowed){
            shell("Aplicaciones inactivas");
            add(body,txt("Para detectar cuándo se usaron por última vez, Android necesita que habilites el acceso de uso para Tutos Criss Cleaner.",13,MUTED,false),8);
            btn("Conceder acceso de uso",new Action(){public void run(){try{startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));}catch(Exception e){startActivity(new Intent(Settings.ACTION_SETTINGS));}}});
            btn("Ver aplicaciones en segundo plano",new Action(){public void run(){showManageableApps("Aplicaciones en segundo plano");}});
            return;
        }
        if(loadingActive)return;
        showLoadingScreen("Aplicaciones inactivas","");
        new Thread(new Runnable(){public void run(){
            final HashMap<String,Long> lastUsed=new HashMap<String,Long>();
            long now=System.currentTimeMillis(),from=now-90L*24L*60L*60L*1000L;
            try{
                android.app.usage.UsageStatsManager usm=(android.app.usage.UsageStatsManager)getSystemService(USAGE_STATS_SERVICE);
                List<android.app.usage.UsageStats> stats=usm.queryUsageStats(android.app.usage.UsageStatsManager.INTERVAL_DAILY,from,now);
                if(stats!=null)for(android.app.usage.UsageStats st:stats){Long old=lastUsed.get(st.getPackageName());if(old==null||st.getLastTimeUsed()>old)lastUsed.put(st.getPackageName(),st.getLastTimeUsed());}
            }catch(Exception e){}
            final ArrayList<ApplicationInfo> inactive=new ArrayList<ApplicationInfo>();
            ArrayList<ApplicationInfo> all=userApplications();
            if(lastUsed.size()>0){for(ApplicationInfo a:all){Long used=lastUsed.get(a.packageName);if(used==null||used.longValue()<now-30L*24L*60L*60L*1000L)inactive.add(a);}}
            runOnUiThread(new Runnable(){public void run(){
                finishLoading();shell("Aplicaciones inactivas");
                if(lastUsed.size()==0){add(body,txt("Android no devolvió historial de uso suficiente. Probá nuevamente después de utilizar el teléfono.",12,MUTED,false),8);}
                else{
                    add(body,txt("Sin uso registrado en los últimos 30 días: "+inactive.size(),14,GREEN,true),8);
                    if(inactive.size()==0)add(body,txt("No se detectaron aplicaciones inactivas.",12,MUTED,false),8);
                    else renderManageableApps(inactive);
                }
                add(body,txt("La detección depende del historial que Android permite consultar. No se desinstala ni se detiene ninguna aplicación automáticamente.",11,MUTED,false),12);
            }});
        }}).start();
    }

    private void batteryManager(){
        shell("Optimización de batería");
        Intent battery=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        String level="No disponible",state="No disponible";
        if(battery!=null){int n=battery.getIntExtra("level",-1),scale=battery.getIntExtra("scale",100);if(n>=0&&scale>0)level=(n*100/scale)+"%";int st=battery.getIntExtra("status",-1);state=st==2?"Cargando":st==5?"Cargada":st==3?"En uso":"Desconocido";}
        boolean saver=false;
        try{PowerManager power=(PowerManager)getSystemService(POWER_SERVICE);if(power!=null)saver=power.isPowerSaveMode();}catch(Exception ignored){}
        LinearLayout panel=card();panel.addView(txt("ESTADO DE LA BATERÍA",11,MUTED,true));add(panel,txt(level,32,accentColor,true),8);panel.addView(txt(state,13,textColor(),false));add(panel,txt("Ahorro de energía: "+(saver?"Activado":"Desactivado"),13,saver?accentColor:textColor(),true),8);add(body,panel,12);
        add(body,txt("PASO 1 · AHORRO DE ENERGÍA",12,accentColor,true),12);
        add(body,txt("Android y Samsung reservan el control del modo ahorro al sistema. Tutos Criss Cleaner no puede activarlo por su cuenta. Tocá el botón para abrir el control oficial y activalo allí.",13,MUTED,false),6);
        btn("Abrir control de ahorro de energía",new Action(){public void run(){try{startActivity(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS));}catch(Exception e){try{startActivity(new Intent(Settings.ACTION_SETTINGS));}catch(Exception ignored){Toast.makeText(MainActivity.this,"No se pudieron abrir los ajustes de batería",Toast.LENGTH_LONG).show();}}}});
        add(body,txt("PASO 2 · IDENTIFICAR QUÉ CONSUME BATERÍA",12,accentColor,true),16);
        add(body,txt("Consultá el consumo por aplicación en el panel del sistema. Desde allí podés detectar qué app está gastando más energía y limitarla si Android ofrece esa opción.",13,MUTED,false),6);
        btn("Abrir consumo de batería",new Action(){public void run(){try{startActivity(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY));}catch(Exception e){try{startActivity(new Intent(Settings.ACTION_SETTINGS));}catch(Exception ignored){Toast.makeText(MainActivity.this,"No se pudo abrir el uso de batería",Toast.LENGTH_LONG).show();}}}});
        add(body,txt("Al volver a esta pantalla, el estado de ahorro se actualizará al entrar nuevamente. No se simula una optimización automática.",11,MUTED,false),14);
    }

    private void permissionManager(){
        shell("Administrador de permisos");
        add(body,txt("Android administra los permisos sensibles. Desde estos ajustes podés revisar cámara, micrófono, ubicación, contactos y otros accesos.",13,MUTED,false),8);
        btn("Abrir ajustes de privacidad",new Action(){public void run(){try{if(Build.VERSION.SDK_INT>=23)startActivity(new Intent(Settings.ACTION_PRIVACY_SETTINGS));else startActivity(new Intent(Settings.ACTION_SETTINGS));}catch(Exception e){startActivity(new Intent(Settings.ACTION_SETTINGS));}}});
        if(Build.VERSION.SDK_INT>=23){
            btn("Permisos de esta aplicación",new Action(){public void run(){try{Intent i=new Intent("android.intent.action.MANAGE_APP_PERMISSIONS");i.putExtra("android.intent.extra.PACKAGE_NAME",getPackageName());startActivity(i);}catch(Exception e){openAppSystemDetails(getPackageName());}}});
        }
    }

    private void analysis(){shell("Análisis");File f=Environment.getExternalStorageDirectory();add(body,txt("Almacenamiento total: "+fmt(f.getTotalSpace())+"\nDisponible: "+fmt(f.getUsableSpace()),17,GREEN,true),12);btn("Analizar archivos basura",new Action(){public void run(){scanJunk();}});btn("Buscar archivos grandes",new Action(){public void run(){scanLarge();}});btn("Buscar duplicados",new Action(){public void run(){scanDuplicates();}});}
    private void tools(){shell("Herramientas");String[] a={"Optimización","Limpiar basura","Duplicados","Instalador APK","Apps instaladas","Archivos grandes","Archivos APK","Explorador","Información"};for(int i=0;i<a.length;i++){final String s=a[i];btn(s,new Action(){public void run(){if("Optimización".equals(s))optimization();else open(s);}});}}
    private void open(String name){
        if("Limpiar basura".equals(name)||"Limpiador basura".equals(name)){scanJunk();return;}
        if("Duplicados".equals(name)){scanDuplicates();return;}
        if("Archivos grandes".equals(name)){scanLarge();return;}
        if("Archivos APK".equals(name)){scanApk();return;}
        shell(name);
        if("Apps instaladas".equals(name)){installedApps();return;}
        if("Instalador APK".equals(name)){
            add(body,txt("Buscá instaladores APK en el teléfono o elegí una carpeta específica.",13,MUTED,false),8);
            btn("Buscar todos los APK del dispositivo",new Action(){public void run(){scanApkForInstaller();}});
            btn("Seleccionar una carpeta",new Action(){public void run(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,REQ_PICK_APK_FOLDER);}});
            btn("Seleccionar un APK individual",new Action(){public void run(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("application/vnd.android.package-archive");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,77);}});return;}
        if("Explorador".equals(name)){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,78);return;}
        if("Información".equals(name)){deviceInformation();return;}
        add(body,txt("Dispositivo: "+Build.MANUFACTURER+" "+Build.MODEL+"\nAndroid: "+Build.VERSION.RELEASE+"\nVersión API: "+Build.VERSION.SDK_INT,15,textColor(),false),12);
    }

    private void infoLine(LinearLayout box,String label,String value){
        LinearLayout line=col();
        TextView key=txt(label.toUpperCase(Locale.ROOT),10,MUTED,true);
        TextView val=txt(value==null||value.length()==0?"No disponible":value,14,textColor(),false);
        val.setPadding(0,dp(2),0,dp(7));
        line.addView(key); line.addView(val); box.addView(line);
    }
    private void infoSection(String title,String[][] values){
        LinearLayout c=card(); add(body,txt(title,16,GREEN,true),13);
        for(int i=0;i<values.length;i++)infoLine(c,values[i][0],values[i][1]);
        add(body,c,6);
    }
    private void deviceInformation(){
        shell("Información");
        add(body,txt("INFORMACIÓN COMPLETA DEL DISPOSITIVO",12,GREEN,true),8);
        String device=Build.MANUFACTURER+" "+Build.MODEL;
        infoSection("Dispositivo",new String[][]{
            {"Fabricante",Build.MANUFACTURER},{"Marca",Build.BRAND},{"Modelo",Build.MODEL},
            {"Nombre del dispositivo",Build.DEVICE},{"Producto",Build.PRODUCT},{"Placa",Build.BOARD},
            {"Hardware",Build.HARDWARE},{"Identificador de compilación",Build.DISPLAY}
        });
        String patch="No disponible";
        if(Build.VERSION.SDK_INT>=23)patch=Build.VERSION.SECURITY_PATCH;
        infoSection("Sistema operativo",new String[][]{
            {"Sistema", "Android"},{"Versión de Android",Build.VERSION.RELEASE},
            {"Nivel API",String.valueOf(Build.VERSION.SDK_INT)},{"Versión incremental",Build.VERSION.INCREMENTAL},
            {"Parche de seguridad",patch},{"Compilación",Build.ID},{"Huella del sistema",Build.FINGERPRINT}
        });
        ActivityManager am=(ActivityManager)getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi=new ActivityManager.MemoryInfo();
        if(am!=null)am.getMemoryInfo(mi);
        String ramTotal=mi.totalMem>0?fmt(mi.totalMem):"No disponible";
        String ramLibre=mi.availMem>0?fmt(mi.availMem):"No disponible";
        String ramUsada=mi.totalMem>0?fmt(mi.totalMem-mi.availMem):"No disponible";
        infoSection("Memoria RAM",new String[][]{
            {"RAM total",ramTotal},{"RAM en uso (estimada)",ramUsada},{"RAM disponible",ramLibre},
            {"Memoria baja",mi.lowMemory?"Sí":"No"}
        });
        File storage=Environment.getDataDirectory();
        long total=storage.getTotalSpace(),free=storage.getUsableSpace();
        File shared=Environment.getExternalStorageDirectory();
        long sharedTotal=shared.getTotalSpace(),sharedFree=shared.getUsableSpace();
        infoSection("Almacenamiento",new String[][]{
            {"Almacenamiento interno total",fmt(total)},{"Almacenamiento interno utilizado",fmt(Math.max(0,total-free))},
            {"Almacenamiento interno disponible",fmt(free)},{"Almacenamiento compartido total",fmt(sharedTotal)},
            {"Almacenamiento compartido utilizado",fmt(Math.max(0,sharedTotal-sharedFree))},
            {"Almacenamiento compartido disponible",fmt(sharedFree)}
        });
        android.util.DisplayMetrics dm=getResources().getDisplayMetrics();
        String abis="";
        if(Build.VERSION.SDK_INT>=21){for(int i=0;i<Build.SUPPORTED_ABIS.length;i++){if(i>0)abis+=", ";abis+=Build.SUPPORTED_ABIS[i];}}
        else abis=Build.CPU_ABI;
        infoSection("Hardware y pantalla",new String[][]{
            {"Procesador / ABI",abis},{"Núcleos de CPU disponibles",String.valueOf(Runtime.getRuntime().availableProcessors())},
            {"Resolución",dm.widthPixels+" × "+dm.heightPixels+" px"},
            {"Densidad",String.format(Locale.getDefault(),"%.2f",dm.density)+" ("+dm.densityDpi+" dpi)"},
            {"Tamaño de pantalla",String.format(Locale.getDefault(),"%.1f × %.1f pulgadas",dm.widthPixels/dm.xdpi,dm.heightPixels/dm.ydpi)}
        });
        Intent battery=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        String batteryLevel="No disponible",batteryStatus="No disponible",batteryHealth="No disponible",batteryTech="No disponible";
        if(battery!=null){
            int level=battery.getIntExtra("level",-1),scale=battery.getIntExtra("scale",100);
            if(level>=0&&scale>0)batteryLevel=(level*100/scale)+"%";
            int st=battery.getIntExtra("status",-1);
            batteryStatus=st==2?"Cargando":st==5?"Completamente cargada":st==3?"Descargando":"Desconocido";
            int h=battery.getIntExtra("health",-1);
            batteryHealth=h==2?"Buena":h==3?"Sobrecalentada":h==4?"Defectuosa":h==5?"Voltaje alto":h==6?"No especificada":"Desconocida";
            batteryTech=battery.getStringExtra("technology");
        }
        infoSection("Batería",new String[][]{{"Nivel",batteryLevel},{"Estado",batteryStatus},{"Salud reportada",batteryHealth},{"Tecnología",batteryTech}});
        infoSection("Estado del dispositivo",new String[][]{
            {"Tiempo desde el último inicio",android.text.format.DateUtils.formatElapsedTime(SystemClock.elapsedRealtime()/1000)},
            {"Versión de la aplicación",getPackageName()},{"Nombre de la app",getApplicationInfo().loadLabel(getPackageManager()).toString()}
        });
        add(body,txt("Algunos datos pueden no estar disponibles porque Android o el fabricante restringen su consulta.",11,MUTED,false),12);
    }
    private boolean ready(){if(!hasAccess()){shell("Permiso necesario");add(body,txt("Android necesita que autorices el acceso a todos los archivos para analizar y borrar elementos seleccionados.",15,textColor(),false),12);btn("Conceder permiso",new Action(){public void run(){requestAccess();}});return false;}return true;}
    // Pantalla de carga reutilizable. El trabajo pesado se ejecuta fuera del hilo visual.
    private void showLoadingScreen(String title,String detail){
        loadingActive=true;
        LinearLayout screen=col();screen.setGravity(Gravity.CENTER);
        screen.setPadding(dp(24),dp(20),dp(24),dp(20));screen.setBackgroundColor(Color.BLACK);
        FanLoadingView fan=new FanLoadingView(this);screen.addView(fan,lp(-1,260));
        TextView heading=txt(title,16,Color.WHITE,true);heading.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hp=lp(-1,-2);hp.topMargin=dp(18);screen.addView(heading,hp);
        TextView message=txt(detail==null||detail.length()==0?"Procesando…":detail,12,Color.rgb(145,155,150),false);
        message.setGravity(Gravity.CENTER);LinearLayout.LayoutParams mp=lp(-1,-2);mp.topMargin=dp(8);screen.addView(message,mp);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        setContentView(screen);getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);
    }
    private void finishLoading(){loadingActive=false;}
    private void runFileScan(final String screenTitle,final String loadingTitle,final String resultTitle,final int mode){
        if(!ready()||loadingActive)return;
        showLoadingScreen(loadingTitle,"Estamos revisando el almacenamiento. No cierres la aplicación.");
        new Thread(new Runnable(){public void run(){
            final ArrayList<File> found=new ArrayList<File>();
            final HashMap<String,File> seen=new HashMap<String,File>();
            try{
                scanTree(Environment.getExternalStorageDirectory(),new FileVisitor(){public void visit(File f){
                    if(!f.isFile())return;
                    String n=f.getName().toLowerCase(Locale.ROOT);
                    if(mode==0){if(n.endsWith(".tmp")||n.endsWith(".temp")||n.endsWith(".log")||n.equals(".ds_store")||n.endsWith(".bak"))found.add(f);}
                    else if(mode==1){if(f.length()>=100L*1024L*1024L)found.add(f);}
                    else if(mode==2){if(n.endsWith(".apk"))found.add(f);}
                    else if(mode==3){if(f.length()>0){String key=f.length()+":"+hash(f);if(!key.endsWith(":")){if(seen.containsKey(key))found.add(f);else seen.put(key,f);}}}
                }},0);
                if(mode==1)Collections.sort(found,new Comparator<File>(){public int compare(File a,File b){return a.length()<b.length()?1:(a.length()==b.length()?0:-1);}});
                if(mode==2)Collections.sort(found,new Comparator<File>(){public int compare(File a,File b){return a.getName().compareToIgnoreCase(b.getName());}});
            }catch(final Exception error){runOnUiThread(new Runnable(){public void run(){finishLoading();Toast.makeText(MainActivity.this,"No se pudo completar el análisis: "+error.getMessage(),Toast.LENGTH_LONG).show();home();}});return;}
            runOnUiThread(new Runnable(){public void run(){
                finishLoading();shell(screenTitle);currentFiles=found;showResults(resultTitle,found);
            }});
        }}).start();
    }
    private void scanJunk(){runFileScan("Archivos basura","Archivos basura","Archivos temporales detectados",0);}
    private void scanApkForInstaller(){
        if(!ready()||loadingActive)return;
        showLoadingScreen("Instalador APK","");
        new Thread(new Runnable(){public void run(){
            final ArrayList<File> found=new ArrayList<File>();
            scanTree(Environment.getExternalStorageDirectory(),new FileVisitor(){public void visit(File f){if(f.isFile()&&f.getName().toLowerCase(Locale.ROOT).endsWith(".apk"))found.add(f);}},0);
            Collections.sort(found,new Comparator<File>(){public int compare(File a,File b){return a.getName().compareToIgnoreCase(b.getName());}});
            runOnUiThread(new Runnable(){public void run(){
                finishLoading();shell("Instalador APK");currentFiles=found;
                resultsTitle="APK encontrados — tocá uno para instalar";
                resultsContainer=col();add(body,resultsContainer,10);renderInstallerRows();
                if(found.isEmpty())add(body,txt("No se encontraron archivos APK.",13,MUTED,false),8);
            }});
        }}).start();
    }

    private void renderInstallerRows(){
        if(resultsContainer==null)return; resultsContainer.removeAllViews();
        add(resultsContainer,txt(resultsTitle+": "+currentFiles.size(),16,GREEN,true),0);
        if(currentFiles.isEmpty()){add(resultsContainer,txt("No se encontraron APK. También podés elegir una carpeta.",13,MUTED,false),8);return;}
        for(final File f:currentFiles){
            LinearLayout r=row();r.setPadding(dp(9),dp(10),dp(9),dp(10));r.setBackground(shape(CARD,Color.rgb(36,45,48),16));
            ImageView icon=new ImageView(this);android.graphics.drawable.Drawable d=apkIcon(f);if(d!=null)icon.setImageDrawable(d);r.addView(icon,lp(46,46));
            LinearLayout info=col();info.setPadding(dp(10),0,0,0);info.addView(txt(apkLabel(f),14,textColor(),true));info.addView(txt(f.getName()+" • "+fmt(f.length()),11,MUTED,false));r.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            TextView install=txt("INSTALAR",11,GREEN,true);r.addView(install,lp(-2,40));click(r,new Action(){public void run(){installApkFile(f);}});add(resultsContainer,r,7);
        }
    }

    private void scanChosenFolder(final Uri tree){
        if(loadingActive)return;
        showLoadingScreen("Instalador APK","");
        new Thread(new Runnable(){public void run(){
            try{
                getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
                folderApks.clear();
                scanDocumentTree(tree,DocumentsContract.getTreeDocumentId(tree),0);
                runOnUiThread(new Runnable(){public void run(){
                    finishLoading();shell("APK de la carpeta");
                    add(body,txt("APK encontrados en la carpeta seleccionada: "+folderApks.size(),16,GREEN,true),8);
                    if(folderApks.isEmpty())add(body,txt("No se encontraron archivos APK en esa carpeta ni en sus subcarpetas.",13,MUTED,false),8);
                    for(final ApkEntry e:folderApks){
                        LinearLayout r=row();r.setPadding(dp(9),dp(10),dp(9),dp(10));r.setBackground(shape(CARD,Color.rgb(36,45,48),16));
                        ImageView icon=new ImageView(MainActivity.this);if(e.icon!=null)icon.setImageDrawable(e.icon);r.addView(icon,lp(46,46));
                        LinearLayout info=col();info.setPadding(dp(10),0,0,0);info.addView(txt(e.label,14,textColor(),true));info.addView(txt(e.name+" • "+fmt(e.size),11,MUTED,false));r.addView(info,new LinearLayout.LayoutParams(0,-2,1));
                        TextView go=txt("INSTALAR",11,GREEN,true);r.addView(go,lp(-2,40));click(r,new Action(){public void run(){installApkUri(e.uri,e.name);}});add(body,r,7);
                    }
                }});
            }catch(final Exception ex){runOnUiThread(new Runnable(){public void run(){finishLoading();Toast.makeText(MainActivity.this,"No se pudo leer la carpeta seleccionada: "+ex.getMessage(),Toast.LENGTH_LONG).show();shell("Instalador APK");}});}
        }}).start();
    }

    private void scanDocumentTree(Uri tree,String parentId,int depth){
        if(depth>15)return;
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,parentId);
        String[] projection={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_SIZE};
        Cursor c=null;
        try{c=getContentResolver().query(children,projection,null,null,null);if(c==null)return;
            while(c.moveToNext()){
                String id=c.getString(0),name=c.getString(1),mime=c.getString(2);long size=c.isNull(3)?0:c.getLong(3);
                if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)){scanDocumentTree(tree,id,depth+1);continue;}
                if(name!=null&&name.toLowerCase(Locale.ROOT).endsWith(".apk")){
                    Uri doc=DocumentsContract.buildDocumentUriUsingTree(tree,id);android.graphics.drawable.Drawable icon=null;String label=name;
                    try{File temp=File.createTempFile("tc_apk_", ".apk",getCacheDir());InputStream in=getContentResolver().openInputStream(doc);FileOutputStream out=new FileOutputStream(temp);byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1)out.write(b,0,n);in.close();out.close();icon=apkIcon(temp);label=apkLabel(temp);temp.delete();}catch(Exception ignored){}
                    folderApks.add(new ApkEntry(doc,name,label,icon,size));
                }
            }
        }finally{if(c!=null)c.close();}
    }

    private void installApkFile(File file){
        try{installApkUri(fileUri(file),file.getName());}
        catch(Exception e){Toast.makeText(this,"No se pudo preparar el APK para instalar.",Toast.LENGTH_LONG).show();}
    }

    private void installApkUri(Uri uri,String name){
        try{
            if(Build.VERSION.SDK_INT>=26&&!getPackageManager().canRequestPackageInstalls()){
                Intent settings=new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName()));startActivity(settings);
                Toast.makeText(this,"Permití instalar aplicaciones desde esta fuente y volvé a tocar INSTALAR.",Toast.LENGTH_LONG).show();return;
            }
            Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(uri,"application/vnd.android.package-archive");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        }catch(Exception e){Toast.makeText(this,"No se pudo abrir el instalador de "+name,Toast.LENGTH_LONG).show();}
    }

    private void scanApk(){runFileScan("Instaladores APK","Instaladores APK","Aplicaciones encontradas",2);}
    private void scanLarge(){runFileScan("Archivos grandes","Archivos grandes","Archivos de 100 MB o más",1);}
    private void scanDuplicates(){runFileScan("Duplicados","Duplicados","Copias duplicadas (se conserva la primera)",3);}
    private String hash(File f){
        try{MessageDigest md=MessageDigest.getInstance("SHA-256");InputStream in=new BufferedInputStream(new FileInputStream(f));byte[] b=new byte[8192];int n;while((n=in.read(b))>0)md.update(b,0,n);in.close();byte[] h=md.digest();StringBuilder s=new StringBuilder();for(int i=0;i<h.length;i++)s.append(String.format(Locale.US,"%02x",h[i]));return s.toString();}
        catch(Exception e){return "";}
    }
    private interface FileVisitor{void visit(File f);}
    private void scanTree(File dir,FileVisitor v,int depth){
        if(depth>12||dir==null||!dir.canRead())return;
        File[] list=dir.listFiles();if(list==null)return;
        for(int i=0;i<list.length;i++){File f=list[i];String path=f.getAbsolutePath();
            if(f.isDirectory()){if(path.contains("/Android/data")||path.contains("/Android/obb")||path.contains("/Android/media"))continue;scanTree(f,v,depth+1);}
            else v.visit(f);
        }
    }
    private String dateText(long millis) {
        if (millis <= 0) return "Fecha no disponible";
        return new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(new Date(millis));
    }

    private android.graphics.drawable.Drawable apkIcon(File file) {
        try {
            PackageManager pm = getPackageManager();
            PackageInfo info = pm.getPackageArchiveInfo(file.getAbsolutePath(), 0);
            if (info != null && info.applicationInfo != null) {
                info.applicationInfo.sourceDir = file.getAbsolutePath();
                info.applicationInfo.publicSourceDir = file.getAbsolutePath();
                return info.applicationInfo.loadIcon(pm);
            }
        } catch (Exception e) { }
        return null;
    }

    private String apkLabel(File file) {
        try {
            PackageManager pm = getPackageManager();
            PackageInfo info = pm.getPackageArchiveInfo(file.getAbsolutePath(), 0);
            if (info != null && info.applicationInfo != null) {
                info.applicationInfo.sourceDir = file.getAbsolutePath();
                info.applicationInfo.publicSourceDir = file.getAbsolutePath();
                CharSequence label = info.applicationInfo.loadLabel(pm);
                if (label != null) return label.toString();
            }
        } catch (Exception e) { }
        return file.getName();
    }

    private void showResults(String title, ArrayList<File> files) {
        refreshHandler.removeCallbacks(resultsRefreshTask);
        resultsTitle=title;
        currentFiles=files;
        resultsContainer=col();
        add(body,resultsContainer,10);
        renderResultRows();
        refreshHandler.postDelayed(resultsRefreshTask,1000L);
    }


    private void renderResultRows(){
        if(resultsContainer==null)return;
        resultsContainer.removeAllViews();
        selectedFiles.retainAll(currentFiles);
        add(resultsContainer,txt(resultsTitle+": "+currentFiles.size(),17,GREEN,true),0);
        if(currentFiles.isEmpty()){add(resultsContainer,txt("No se encontraron archivos.",14,MUTED,false),10);return;}
        LinearLayout selectionBar=row();
        TextView all=txt("Seleccionar todo",12,GREEN,true);all.setGravity(Gravity.CENTER);
        selectionBar.addView(all,new LinearLayout.LayoutParams(0,dp(44),1));
        click(all,new Action(){public void run(){selectedFiles.clear();selectedFiles.addAll(currentFiles);renderResultRows();}});
        TextView none=txt("Deseleccionar",12,MUTED,true);none.setGravity(Gravity.CENTER);
        selectionBar.addView(none,new LinearLayout.LayoutParams(0,dp(44),1));
        click(none,new Action(){public void run(){selectedFiles.clear();renderResultRows();}});
        add(resultsContainer,selectionBar,6);
        long selectedBytes=0L;for(File f:selectedFiles)if(f!=null&&f.exists())selectedBytes+=f.length();
        add(resultsContainer,txt("Seleccionados: "+selectedFiles.size()+" • "+fmt(selectedBytes),12,MUTED,true),2);
        btnIn(resultsContainer,"ELIMINAR SELECCIONADOS",new Action(){public void run(){
            if(selectedFiles.isEmpty()){Toast.makeText(MainActivity.this,"Seleccioná al menos un archivo.",Toast.LENGTH_SHORT).show();return;}
            confirmDelete(new ArrayList<File>(selectedFiles));
        }});
        int limit=Math.min(currentFiles.size(),300);
        for(int i=0;i<limit;i++){
            final File f=currentFiles.get(i);
            LinearLayout item=row();item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(9),dp(10),dp(9),dp(10));item.setBackground(shape(CARD,Color.rgb(36,45,48),18));
            CheckBox check=new CheckBox(this);check.setButtonTintList(android.content.res.ColorStateList.valueOf(accentColor));
            check.setChecked(selectedFiles.contains(f));
            item.addView(check,lp(42,48));
            if(f.getName().toLowerCase(Locale.ROOT).endsWith(".apk")){
                ImageView appIcon=new ImageView(this);android.graphics.drawable.Drawable d=apkIcon(f);
                if(d!=null)appIcon.setImageDrawable(d);item.addView(appIcon,lp(42,48));
            }else item.addView(fileTypeBadge(f),lp(42,48));
            LinearLayout info=col();info.setPadding(dp(9),0,dp(5),0);
            String mainName=f.getName().toLowerCase(Locale.ROOT).endsWith(".apk")?apkLabel(f):f.getName();
            info.addView(txt(mainName,14,textColor(),true));
            if(!mainName.equals(f.getName()))info.addView(txt(f.getName(),11,MUTED,false));
            info.addView(txt("Tipo: "+fileTypeName(f),11,MUTED,false));
            info.addView(txt("Tamaño: "+fmt(f.length()),12,MUTED,false));
            info.addView(txt("Modificado: "+dateText(f.lastModified()),12,MUTED,false));
            item.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            TextView more=txt("⋮",23,GREEN,true);more.setGravity(Gravity.CENTER);item.addView(more,lp(30,44));
            check.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener(){public void onCheckedChanged(CompoundButton b,boolean checked){
                if(checked)selectedFiles.add(f);else selectedFiles.remove(f);
                refreshSelectionSummary();
            }});
            click(item,new Action(){public void run(){showFileActions(f);}});
            click(more,new Action(){public void run(){showFileActions(f);}});
            add(resultsContainer,item,8);
        }
        if(currentFiles.size()>300)add(resultsContainer,txt("Se muestran los primeros 300 resultados.",12,MUTED,false),8);
    }
    private void refreshSelectionSummary(){if(resultsContainer!=null)renderResultRows();}

    private void btnIn(LinearLayout parent,String label,Action action){
        TextView t=txt(label,13,BG,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(12),dp(13),dp(12),dp(13));
        t.setBackground(shape(GREEN,0,16));click(t,action);add(parent,t,10);
    }

    private String extensionOf(File f){
        String n=f.getName();int dot=n.lastIndexOf('.');
        return dot>=0&&dot<n.length()-1?n.substring(dot+1).toLowerCase(Locale.ROOT):"";
    }

    private String fileTypeName(File f){
        String e=extensionOf(f);
        if(e.equals("iso")||e.equals("bin")||e.equals("img")||e.equals("cue")||e.equals("chd")||e.equals("cso")||e.equals("wbfs")||e.equals("nsp")||e.equals("xci"))return "Imagen de disco";
        if(e.equals("mp4")||e.equals("mkv")||e.equals("avi")||e.equals("mov")||e.equals("webm")||e.equals("3gp")||e.equals("mpeg")||e.equals("mpg")||e.equals("ts")||e.equals("m4v"))return "Video";
        if(e.equals("mp3")||e.equals("wav")||e.equals("flac")||e.equals("aac")||e.equals("ogg")||e.equals("m4a")||e.equals("wma")||e.equals("opus")||e.equals("mid")||e.equals("midi"))return "Audio";
        if(e.equals("jpg")||e.equals("jpeg")||e.equals("png")||e.equals("gif")||e.equals("webp")||e.equals("bmp")||e.equals("heic")||e.equals("heif")||e.equals("tif")||e.equals("tiff")||e.equals("svg")||e.equals("ico")||e.equals("raw")||e.equals("dng"))return "Imagen";
        if(e.equals("zip")||e.equals("rar")||e.equals("7z")||e.equals("tar")||e.equals("gz")||e.equals("bz2")||e.equals("xz")||e.equals("zst")||e.equals("tgz")||e.equals("lz4")||e.equals("cab")||e.equals("arj"))return "Comprimido";
        if(e.equals("txt")||e.equals("log")||e.equals("md")||e.equals("rtf")||e.equals("csv")||e.equals("ini")||e.equals("cfg")||e.equals("conf")||e.equals("xml")||e.equals("json")||e.equals("yaml")||e.equals("yml")||e.equals("properties"))return "Texto";
        if(e.equals("pdf"))return "Documento PDF";
        if(e.equals("doc")||e.equals("docx")||e.equals("odt")||e.equals("pages"))return "Documento";
        if(e.equals("xls")||e.equals("xlsx")||e.equals("ods")||e.equals("numbers"))return "Planilla";
        if(e.equals("ppt")||e.equals("pptx")||e.equals("odp")||e.equals("key"))return "Presentación";
        if(e.equals("apk")||e.equals("aab")||e.equals("xapk")||e.equals("apks"))return "Aplicación Android";
        if(e.equals("java")||e.equals("kt")||e.equals("kts")||e.equals("c")||e.equals("h")||e.equals("cpp")||e.equals("hpp")||e.equals("cs")||e.equals("py")||e.equals("js")||e.equals("ts")||e.equals("html")||e.equals("css")||e.equals("php")||e.equals("sh")||e.equals("bat")||e.equals("gradle")||e.equals("sql"))return "Código";
        if(e.equals("exe")||e.equals("dll")||e.equals("so")||e.equals("elf")||e.equals("bin"))return "Ejecutable / sistema";
        if(e.length()==0)return "Archivo sin extensión";
        String mime=MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
        if(mime!=null){
            if(mime.startsWith("image/"))return "Imagen";
            if(mime.startsWith("video/"))return "Video";
            if(mime.startsWith("audio/"))return "Audio";
            if(mime.startsWith("text/"))return "Texto";
            if(mime.equals("application/pdf"))return "Documento PDF";
            if(mime.contains("zip")||mime.contains("compressed")||mime.contains("archive"))return "Comprimido";
            if(mime.contains("word")||mime.contains("document"))return "Documento";
            if(mime.contains("excel")||mime.contains("spreadsheet"))return "Planilla";
            if(mime.contains("powerpoint")||mime.contains("presentation"))return "Presentación";
            return "Archivo reconocido";
        }
        return "Archivo desconocido";
    }

    private TextView fileTypeBadge(File f){
        String e=extensionOf(f), label="FILE";int color=Color.rgb(100,116,130);
        if(e.equals("iso")||e.equals("img")||e.equals("bin")||e.equals("cue")||e.equals("chd")||e.equals("cso")){label="ISO";color=Color.rgb(150,95,220);}
        else if(e.equals("mp4")||e.equals("mkv")||e.equals("avi")||e.equals("mov")||e.equals("webm")||e.equals("3gp")||e.equals("m4v")){label="▶";color=Color.rgb(220,65,65);}
        else if(e.equals("mp3")||e.equals("wav")||e.equals("flac")||e.equals("aac")||e.equals("ogg")||e.equals("m4a")||e.equals("opus")){label="♫";color=Color.rgb(35,150,220);}
        else if(e.equals("jpg")||e.equals("jpeg")||e.equals("png")||e.equals("gif")||e.equals("webp")||e.equals("bmp")||e.equals("heic")||e.equals("svg")||e.equals("dng")){label="IMG";color=Color.rgb(45,170,115);}
        else if(e.equals("zip")||e.equals("rar")||e.equals("7z")||e.equals("tar")||e.equals("gz")||e.equals("bz2")||e.equals("xz")||e.equals("tgz")||e.equals("zst")){label="ZIP";color=Color.rgb(205,145,45);}
        else if(e.equals("txt")||e.equals("log")||e.equals("md")||e.equals("csv")||e.equals("ini")||e.equals("xml")||e.equals("json")||e.equals("yaml")||e.equals("yml")){label="TXT";color=Color.rgb(70,145,210);}
        else if(e.equals("pdf")){label="PDF";color=Color.rgb(210,65,65);}
        else if(e.equals("doc")||e.equals("docx")||e.equals("odt")){label="DOC";color=Color.rgb(55,105,200);}
        else if(e.equals("xls")||e.equals("xlsx")||e.equals("ods")){label="XLS";color=Color.rgb(45,145,90);}
        else if(e.equals("ppt")||e.equals("pptx")||e.equals("odp")){label="PPT";color=Color.rgb(210,105,45);}
        else if(e.equals("apk")||e.equals("aab")||e.equals("xapk")||e.equals("apks")){label="APK";color=Color.rgb(55,175,105);}
        else if(e.equals("java")||e.equals("kt")||e.equals("c")||e.equals("cpp")||e.equals("h")||e.equals("py")||e.equals("js")||e.equals("html")||e.equals("css")||e.equals("php")||e.equals("sh")||e.equals("sql")){label="</>";color=Color.rgb(100,115,210);}
        else {
            String mime=MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
            if(mime!=null&&mime.startsWith("image/")){label="IMG";color=Color.rgb(45,170,115);}
            else if(mime!=null&&mime.startsWith("video/")){label="▶";color=Color.rgb(220,65,65);}
            else if(mime!=null&&mime.startsWith("audio/")){label="♫";color=Color.rgb(35,150,220);}
            else if(mime!=null&&mime.startsWith("text/")){label="TXT";color=Color.rgb(70,145,210);}
            else if(mime!=null&&mime.equals("application/pdf")){label="PDF";color=Color.rgb(210,65,65);}
            else if(mime!=null&&(mime.contains("zip")||mime.contains("compressed")||mime.contains("archive"))){label="ZIP";color=Color.rgb(205,145,45);}
            else if(e.length()==0){label="?";color=Color.rgb(105,105,105);}
        }
        TextView badge=txt(label, label.length()>3?11:17,textColor(),true);badge.setGravity(Gravity.CENTER);badge.setBackground(shape(color,0,12));return badge;
    }

    private Uri fileUri(File file) throws Exception {
        if (file == null || !file.exists() || !file.isFile()) throw new FileNotFoundException("Archivo inexistente");
        String path = file.getCanonicalPath();
        Uri.Builder builder = new Uri.Builder();
        builder.scheme("content");
        builder.authority(getPackageName()+".fileprovider");
        builder.appendPath("files");
        builder.appendPath(path);
        return builder.build();
    }

    // Proveedor propio: evita depender de AndroidX Core en App IDE Maker.
    public static class LocalFileProvider extends android.content.ContentProvider {
        @Override public boolean onCreate() { return true; }

        private File fileFromUri(Uri uri) throws FileNotFoundException {
            try {
                if (uri == null || !"content".equals(uri.getScheme())) throw new Exception();
                String authority = getContext().getPackageName()+".fileprovider";
                if (!authority.equals(uri.getAuthority())) throw new Exception();
                java.util.List<String> parts = uri.getPathSegments();
                if (parts.size() < 2 || !"files".equals(parts.get(0))) throw new Exception();
                StringBuilder path = new StringBuilder();
                for (int i=1;i<parts.size();i++) {
                    if (i>1) path.append('/');
                    path.append(parts.get(i));
                }
                File file = new File("/"+path.toString()).getCanonicalFile();
                if (!file.isFile()) throw new Exception();
                String absolute = file.getCanonicalPath();
                Context c = getContext();
                ArrayList<File> roots = new ArrayList<File>();
                roots.add(Environment.getExternalStorageDirectory());
                roots.add(c.getFilesDir());
                roots.add(c.getCacheDir());
                File ext = c.getExternalFilesDir(null);
                if (ext != null) roots.add(ext);
                File extCache = c.getExternalCacheDir();
                if (extCache != null) roots.add(extCache);
                boolean allowed = false;
                for (File root : roots) {
                    if (root == null) continue;
                    String base = root.getCanonicalPath();
                    if (absolute.equals(base) || absolute.startsWith(base+File.separator)) { allowed=true; break; }
                }
                if (!allowed) throw new Exception();
                return file;
            } catch (Exception e) { throw new FileNotFoundException("Ruta no permitida o archivo inexistente"); }
        }

        @Override public android.os.ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            if (!"r".equals(mode)) throw new FileNotFoundException("Solo lectura");
            return ParcelFileDescriptor.open(fileFromUri(uri), ParcelFileDescriptor.MODE_READ_ONLY);
        }

        @Override public String getType(Uri uri) {
            File f;
            try { f=fileFromUri(uri); } catch(Exception e) { return "application/octet-stream"; }
            String name=f.getName(); int dot=name.lastIndexOf('.');
            if (dot>=0 && dot<name.length()-1) {
                String type=MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(dot+1).toLowerCase(Locale.ROOT));
                if (type!=null) return type;
            }
            return "application/octet-stream";
        }

        @Override public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
            File f;
            try { f=fileFromUri(uri); } catch(Exception e) { return null; }
            String[] cols = projection;
            if (cols==null) cols=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
            MatrixCursor cursor=new MatrixCursor(cols);
            Object[] values=new Object[cols.length];
            for (int i=0;i<cols.length;i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) values[i]=f.getName();
                else if (OpenableColumns.SIZE.equals(cols[i])) values[i]=f.length();
                else values[i]=null;
            }
            cursor.addRow(values);
            return cursor;
        }

        @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException("Solo lectura"); }
        @Override public int delete(Uri uri, String selection, String[] selectionArgs) { throw new UnsupportedOperationException("Solo lectura"); }
        @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { throw new UnsupportedOperationException("Solo lectura"); }
    }

    private String mimeFor(File file) {
        String name=file.getName();
        int dot=name.lastIndexOf('.');
        if(dot>=0 && dot<name.length()-1){
            String ext=name.substring(dot+1).toLowerCase(Locale.ROOT);
            String type=MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if(type!=null)return type;
        }
        return "application/octet-stream";
    }

    private void openFile(File file) {
        try {
            Uri uri=fileUri(file);
            String mime=mimeFor(file);
            Intent intent=new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri,mime);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent,"Abrir archivo con"));
        } catch(Exception e) {
            Toast.makeText(this,"No hay una aplicación compatible o no se pudo abrir el archivo.",Toast.LENGTH_LONG).show();
        }
    }

    private void shareFile(File file) {
        try {
            Uri uri=fileUri(file);
            Intent intent=new Intent(Intent.ACTION_SEND);
            intent.setType(mimeFor(file));
            intent.putExtra(Intent.EXTRA_STREAM,uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent,"Compartir archivo"));
        } catch(Exception e) {
            Toast.makeText(this,"No se pudo compartir el archivo.",Toast.LENGTH_SHORT).show();
        }
    }

    private void showFileActions(final File file) {
        final boolean apk=file.getName().toLowerCase(Locale.ROOT).endsWith(".apk");
        String[] actions=apk
            ? new String[]{"Instalar", "Compartir", "Detalles", "Eliminar"}
            : new String[]{"Abrir", "Compartir", "Detalles", "Eliminar"};
        new AlertDialog.Builder(this).setTitle(file.getName()).setItems(actions,new DialogInterface.OnClickListener(){
            public void onClick(DialogInterface dialog,int which){
                if(apk){
                    if(which==0)openFile(file);
                    else if(which==1)shareFile(file);
                    else if(which==2)showFileDetails(file);
                    else if(which==3)confirmDeleteOne(file);
                } else {
                    if(which==0)openFile(file);
                    else if(which==1)shareFile(file);
                    else if(which==2)showFileDetails(file);
                    else if(which==3)confirmDeleteOne(file);
                }
            }
        }).show();
    }

    private void showFileDetails(File f) {
        String details="Nombre: "+f.getName()+"\nUbicación: "+f.getAbsolutePath()
            +"\nTamaño: "+fmt(f.length())+"\nFecha de modificación: "+dateText(f.lastModified());
        if(f.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) details="Aplicación: "+apkLabel(f)+"\n"+details;
        new AlertDialog.Builder(this).setTitle("Detalles del archivo").setMessage(details).setPositiveButton("Cerrar",null).show();
    }
    private void confirmDeleteOne(final File f){new AlertDialog.Builder(this).setTitle("Eliminar archivo").setMessage("¿Querés eliminar "+f.getName()+"?\n"+fmt(f.length())).setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int w){boolean ok=f.delete();Toast.makeText(MainActivity.this,ok?"Archivo eliminado":"Android no permitió eliminarlo",Toast.LENGTH_SHORT).show();if(ok){currentFiles.remove(f);selectedFiles.remove(f);renderResultRows();}}}).show();}
    private void confirmDelete(final ArrayList<File> files){new AlertDialog.Builder(this).setTitle("Confirmar limpieza").setMessage("Se intentará eliminar "+files.size()+" archivos seleccionados. Esta acción no se puede deshacer.").setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int w){if(loadingActive)return;showLoadingScreen("Limpiar archivos","");new Thread(new Runnable(){public void run(){int deleted=0;long bytes=0;for(int i=0;i<files.size();i++){File f=files.get(i);long len=f.length();if(f.delete()){deleted++;bytes+=len;}}final int count=deleted;final long totalBytes=bytes;runOnUiThread(new Runnable(){public void run(){finishLoading();for(int i=currentFiles.size()-1;i>=0;i--)if(!currentFiles.get(i).exists()){selectedFiles.remove(currentFiles.get(i));currentFiles.remove(i);}selectedFiles.clear();shell("Resultados");showResults(resultsTitle,currentFiles);Toast.makeText(MainActivity.this,"Eliminados: "+count+" • Liberados: "+fmt(totalBytes),Toast.LENGTH_LONG).show();}});}}).start();}}).show();}
    private void installedApps(){
        if(loadingActive)return;
        showLoadingScreen("Apps instaladas","");
        new Thread(new Runnable(){public void run(){
            final PackageManager pm=getPackageManager();
            final ArrayList<ApplicationInfo> apps=new ArrayList<ApplicationInfo>();
            try{
                List<ApplicationInfo> all=pm.getInstalledApplications(PackageManager.GET_META_DATA);
                for(ApplicationInfo a:all){boolean system=(a.flags & ApplicationInfo.FLAG_SYSTEM)!=0;boolean updatedSystem=(a.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)!=0;if(!system&&!updatedSystem)apps.add(a);}
                Collections.sort(apps,new Comparator<ApplicationInfo>(){public int compare(ApplicationInfo a,ApplicationInfo b){return pm.getApplicationLabel(a).toString().compareToIgnoreCase(pm.getApplicationLabel(b).toString());}});
            }catch(Exception e){}
            runOnUiThread(new Runnable(){public void run(){finishLoading();shell("Apps instaladas");btn("Seleccionar aplicaciones para desinstalar",new Action(){public void run(){uninstallManager();}});renderInstalledApps(apps,pm);}});
        }}).start();
    }
    private void renderInstalledApps(ArrayList<ApplicationInfo> apps,PackageManager pm){
        add(body,txt("Aplicaciones instaladas por el usuario: "+apps.size(),15,GREEN,true),8);
        for(int i=0;i<apps.size();i++){
            final ApplicationInfo a=apps.get(i);
            LinearLayout r=row();r.setPadding(dp(12),dp(12),dp(12),dp(12));r.setBackground(shape(CARD,Color.rgb(36,45,48),18));
            ImageView icon=new ImageView(this);
            try{icon.setImageDrawable(pm.getApplicationIcon(a));}catch(Exception e){}
            r.addView(icon,lp(46,46));
            LinearLayout info=col();info.setPadding(dp(12),0,dp(5),0);
            info.addView(txt(pm.getApplicationLabel(a).toString(),14,textColor(),true));
            info.addView(txt(a.packageName,11,MUTED,false));
            try{
                PackageInfo pi=pm.getPackageInfo(a.packageName,0);
                String version=pi.versionName==null?"Versión no disponible":pi.versionName;
                info.addView(txt("Versión: "+version,11,MUTED,false));
            }catch(Exception e){}
            r.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            TextView more=txt("⋮",23,GREEN,true);more.setGravity(Gravity.CENTER);r.addView(more,lp(36,44));
            click(r,new Action(){public void run(){showAppActions(a);}});
            click(more,new Action(){public void run(){showAppActions(a);}});
            add(body,r,8);
        }
    }

    private void showAppActions(final ApplicationInfo app){
        final String[] actions={"Backup", "Información de la aplicación", "Desinstalar"};
        new AlertDialog.Builder(this).setTitle(getPackageManager().getApplicationLabel(app)).setItems(actions,new DialogInterface.OnClickListener(){
            public void onClick(DialogInterface d,int which){
                if(which==0)backupApk(app);
                else if(which==1){try{Intent i=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+app.packageName));startActivity(i);}catch(Exception e){}}
                else if(which==2){
                    try{
                        Uri packageUri=Uri.fromParts("package",app.packageName,null);
                        Intent uninstall=new Intent(Intent.ACTION_UNINSTALL_PACKAGE);
                        uninstall.setData(packageUri);
                        uninstall.putExtra(Intent.EXTRA_RETURN_RESULT,true);
                        uninstall.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        if(uninstall.resolveActivity(getPackageManager())!=null){
                            startActivity(uninstall);
                        }else{
                            Intent fallback=new Intent(Intent.ACTION_DELETE,packageUri);
                            if(fallback.resolveActivity(getPackageManager())!=null)startActivity(fallback);
                            else Toast.makeText(MainActivity.this,"Android no encontró el desinstalador del sistema",Toast.LENGTH_LONG).show();
                        }
                    }catch(Exception e){
                        Toast.makeText(MainActivity.this,"No se pudo abrir la confirmación de desinstalación: "+e.getMessage(),Toast.LENGTH_LONG).show();
                    }
                }
            }
        }).show();
    }

    private void backupApk(final ApplicationInfo app){
        if(loadingActive)return;
        showLoadingScreen("Backup","");
        new Thread(new Runnable(){public void run(){
            String message=null;String error=null;
            try{
                File rootDir=Environment.getExternalStorageDirectory();
                File dir=new File(rootDir,"Backup TC");
                if(!dir.exists()&&!dir.mkdirs())throw new IOException("No se pudo crear Backup TC");
                String label=getPackageManager().getApplicationLabel(app).toString().replaceAll("[^a-zA-Z0-9._-]","_");
                String pkg=app.packageName.replaceAll("[^a-zA-Z0-9._-]","_");
                File base=new File(app.sourceDir);copyFile(base,new File(dir,label+"_"+pkg+".apk"));
                int extras=0;
                if(Build.VERSION.SDK_INT>=21&&app.splitSourceDirs!=null){for(int i=0;i<app.splitSourceDirs.length;i++){File split=new File(app.splitSourceDirs[i]);copyFile(split,new File(dir,label+"_"+pkg+"_split"+(i+1)+".apk"));extras++;}}
                message="Backup guardado en: "+dir.getAbsolutePath();if(extras>0)message+="\nIncluye APK base y "+extras+" componentes adicionales.";
            }catch(Exception e){error="No se pudo crear el backup: "+e.getMessage();}
            final String done=message,failed=error;
            runOnUiThread(new Runnable(){public void run(){finishLoading();if(failed!=null)Toast.makeText(MainActivity.this,failed,Toast.LENGTH_LONG).show();else Toast.makeText(MainActivity.this,done,Toast.LENGTH_LONG).show();installedApps();}});
        }}).start();
    }

    private void copyFile(File source,File target)throws IOException{
        if(source==null||!source.isFile())throw new FileNotFoundException("No se encontró el APK original");
        InputStream in=new BufferedInputStream(new FileInputStream(source));
        OutputStream out=new BufferedOutputStream(new FileOutputStream(target));
        try{byte[] buffer=new byte[16384];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);out.flush();}
        finally{try{in.close();}catch(Exception ignored){}try{out.close();}catch(Exception ignored){}}
    }

    @Override protected void onDestroy(){
        refreshHandler.removeCallbacks(resultsRefreshTask);
        super.onDestroy();
    }

    protected void onActivityResult(int req,int res,Intent data){
        super.onActivityResult(req,res,data);
        if(req==REQ_UNINSTALL_APP){launchNextUninstall();return;}
        if(res==RESULT_OK&&data!=null&&data.getData()!=null){
            if(req==77)installApkUri(data.getData(),"APK seleccionado");
            else if(req==REQ_PICK_APK_FOLDER)scanChosenFolder(data.getData());
            else if(req==REQ_BACKGROUND_IMAGE){
                Uri uri=data.getData();
                try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
                prefs.edit().putString("background_image",uri.toString()).apply();home();
                Toast.makeText(this,"Imagen de fondo aplicada",Toast.LENGTH_SHORT).show();
            }
        }
    }
}