package com.orbit.chromevpn;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.net.VpnService;
import android.os.*;
import android.graphics.Color;
import android.view.View;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
    private EditText servers, interval;
    private TextView state, ip;
    private Button connect, rotate, disconnect, importList;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean importing=false;
    private final Runnable refresh=new Runnable(){public void run(){
        state.setText(OrbitService.status);ip.setText("Tested endpoint exit: "+OrbitService.exit);
        boolean busy=OrbitService.busy, running=OrbitService.running;
        connect.setEnabled(!busy&&!running&&!importing);rotate.setEnabled(running&&!busy);importList.setEnabled(!busy&&!running&&!importing);
        handler.postDelayed(this,750);
    }};
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private TextView label(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(Color.WHITE);return t;}
    private Button button(LinearLayout l,String s,Runnable r){Button b=new Button(this);b.setText(s);b.setOnClickListener(v->r.run());l.addView(b);return b;}
    @Override public void onCreate(Bundle b){super.onCreate(b);
        ScrollView scroll=new ScrollView(this);LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(20),dp(40),dp(20),dp(24));root.setBackgroundColor(Color.rgb(17,23,35));scroll.addView(root);setContentView(scroll);
        root.addView(label("ORBIT",32));root.addView(label("Android • Chrome-only tunnel",16));
        state=label("Disconnected",20);root.addView(state);ip=label("Tested endpoint exit: —",15);root.addView(ip);
        root.addView(label("SOCKS5 servers (one IPv4:port per line)",15));
        servers=new EditText(this);servers.setTextColor(Color.WHITE);servers.setMinLines(4);servers.setHint("Enter authorised SOCKS5 endpoints");servers.setText(getPreferences(0).getString("pool",""));root.addView(servers);
        importList=button(root,"Import public test candidates",this::askImport);
        root.addView(label("Rotate every N minutes (0 = manual)",15));interval=new EditText(this);interval.setInputType(2);interval.setText("1");root.addView(interval);
        connect=button(root,"Connect Chrome",this::prepare);
        rotate=button(root,"Rotate now",()->command("rotate"));
        disconnect=button(root,"Disconnect",()->command("stop"));
        button(root,"Verify in Chrome",()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://api.ipify.org/?t="+System.nanoTime())).setPackage("com.android.chrome"));}catch(Exception e){toast("Chrome stable is not installed");}});
        root.addView(label("No login or API key. Public proxies are untrusted. Do not use them for accounts, payments or private traffic. The endpoint test does not establish that Chrome itself is using the tunnel.",14));
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void askImport(){new AlertDialog.Builder(this).setTitle("Untrusted public proxies").setMessage("These are not security-vetted. This app routes all Chrome traffic, not only test domains. Use only on an isolated test browser without sensitive sessions. Import SOCKS5 candidates for testing?").setNegativeButton("Cancel",null).setPositiveButton("Import",(d,w)->{importing=true;new Thread(()->{try{List<ProxyPool.Endpoint> p=ProxyPool.importPublic();StringBuilder s=new StringBuilder();for(ProxyPool.Endpoint e:p)s.append(e).append('\n');runOnUiThread(()->{servers.setText(s.toString());toast(p.size()+" SOCKS5 candidates, not verified");});}catch(Exception e){runOnUiThread(()->toast("Import failed: "+e.getMessage()));}finally{runOnUiThread(()->importing=false);}}).start();}).show();}
    private void prepare(){try{if(ProxyPool.parse(servers.getText().toString()).isEmpty())throw new Exception("Add a SOCKS5 server first");int m=Integer.parseInt(interval.getText().toString());if(m<0||m>60)throw new Exception("Enter 0–60 minutes");Intent consent=VpnService.prepare(this);if(consent!=null)startActivityForResult(consent,42);else startTunnel();}catch(Exception e){toast(e.getMessage());}}
    @Override protected void onActivityResult(int r,int result,Intent data){super.onActivityResult(r,result,data);if(r==42&&result==RESULT_OK)startTunnel();}
    private void startTunnel(){String raw=servers.getText().toString();getPreferences(0).edit().putString("pool",raw).apply();startForegroundService(new Intent(this,OrbitService.class).setAction("connect").putExtra("pool",raw).putExtra("minutes",Integer.parseInt(interval.getText().toString())));}
    private void command(String cmd){startService(new Intent(this,OrbitService.class).setAction(cmd));}
    @Override protected void onResume(){super.onResume();handler.post(refresh);}
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
}
