package com.orbit.chromevpn;

import android.app.*;
import android.content.*;
import android.net.VpnService;
import android.os.*;
import hev.htproxy.TProxyService;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public final class OrbitService extends VpnService {
    static volatile String status="Disconnected", exit="—";
    static volatile boolean running=false, busy=false;
    private final ScheduledExecutorService executor=Executors.newSingleThreadScheduledExecutor();
    private ScheduledFuture<?> timer;
    private ParcelFileDescriptor tun;
    private ProxyPool.Endpoint active;
    private String baseline;
    private List<ProxyPool.Endpoint> pool=Collections.emptyList();
    private volatile boolean stopRequested;
    private boolean engineStarted;
    private int minutes;
    private final String channel="orbit_vpn";
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null){stopSelf();return START_NOT_STICKY;}
        String action=intent.getAction();
        if("stop".equals(action)){
            stopRequested=true;
            executor.execute(()->{cleanup();report("Disconnected");stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();});
            return START_NOT_STICKY;
        }
        if("rotate".equals(action)){
            if(running&&!busy&&!stopRequested)executor.execute(()->rotate(false));
            return START_NOT_STICKY;
        }
        if(!"connect".equals(action)||running||busy)return START_NOT_STICKY;
        stopRequested=false;busy=true; report("Preparing Chrome VPN…");
        startForeground(10,notification());
        String raw=intent.getStringExtra("pool"); minutes=intent.getIntExtra("minutes",1);
        executor.execute(()->{
            try {
                pool=ProxyPool.parse(raw==null?"":raw);
                if(pool.isEmpty())throw new IOException("No SOCKS5 endpoints configured");
                baseline=ProxyPool.exit(null);
                rotate(true);
                if(running&&minutes>0&&!stopRequested)timer=executor.scheduleWithFixedDelay(()->rotate(false),minutes,minutes,TimeUnit.MINUTES);
            }catch(Exception|LinkageError e){fail(e);}
            finally{busy=false;}
        });
        return START_NOT_STICKY;
    }
    private Notification notification(){
        NotificationManager m=getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(channel,"Orbit VPN",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,OrbitService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,channel).setContentTitle("Orbit · Chrome only").setContentText(status).setSmallIcon(android.R.drawable.stat_sys_warning).setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null,"Disconnect",stop).build()).build();
    }
    private void report(String s){status=s;if(running||busy)getSystemService(NotificationManager.class).notify(10,notification());}
    private void rotate(boolean initial){
        if(stopRequested||(!initial&&!running))return;
        busy=true;
        try{
            ArrayList<ProxyPool.Endpoint> choices=new ArrayList<>(pool);choices.remove(active);Collections.shuffle(choices);
            ProxyPool.Endpoint next=null;String nextIP=null;
            for(int i=0;i<Math.min(12,choices.size())&&!stopRequested;i++){
                report("Testing SOCKS5 endpoint "+(i+1)+"/"+Math.min(12,choices.size()));
                try{String ip=ProxyPool.exit(choices.get(i));if(!ip.equals(baseline)&&!ip.equals(exit)){next=choices.get(i);nextIP=ip;break;}}catch(Exception ignored){}
            }
            if(stopRequested)return;
            if(next==null){
                if(initial)throw new IOException("No reachable endpoint with a different exit IP");
                report("No alternative verified; previous tunnel retained");return;
            }
            if(tun==null){
                // Orbit itself is outside this allow-list, so its upstream sockets cannot loop into the TUN.
                tun=new Builder().setSession("Orbit Chrome").setMtu(1500)
                    .addAllowedApplication("com.android.chrome")
                    .addAddress("198.18.0.1",24).addRoute("0.0.0.0",0)
                    .addAddress("fd00:198:18::1",64).addRoute("::",0)
                    .addDnsServer("198.18.0.2").setBlocking(false).establish();
                if(tun==null)throw new IOException("Android VPN permission not granted");
            }
            // Keep TUN open on rotation; pause forwarding rather than intentionally routing Chrome direct.
            if(engineStarted){if(!TProxyService.TProxyStopService())throw new IOException("Tunnel engine stop failed");engineStarted=false;}
            File cfg=new File(getFilesDir(),"tunnel.yml");
            String yaml="tunnel:\n  mtu: 1500\n  ipv4: 198.18.0.1\n  ipv6: 'fd00:198:18::1'\nsocks5:\n  address: '"+next.host()+"'\n  port: "+next.port()+"\n  udp: 'udp'\nmapdns:\n  address: 198.18.0.2\n  port: 53\n  network: 100.64.0.0\n  netmask: 255.192.0.0\n  cache-size: 10000\nmisc:\n  connect-timeout: 8000\n  log-level: error\n";
            try(FileOutputStream o=new FileOutputStream(cfg)){o.write(yaml.getBytes(StandardCharsets.UTF_8));}
            if(!TProxyService.TProxyStartService(cfg.getAbsolutePath(),tun.getFd()))throw new IOException("Tunnel engine start failed");
            engineStarted=true;
            if(!TProxyService.TProxyIsRunning())throw new IOException("Tunnel engine not running");
            active=next;exit=nextIP;running=true;
            report("Tunnel started • endpoint IP tested; verify in Chrome");
        }catch(Exception|LinkageError e){fail(e);}finally{busy=false;}
    }
    private void fail(Throwable t){
        // Keep an established TUN in place on engine failure until explicit disconnect.
        running=false;exit="—";active=null;
        if(timer!=null)timer.cancel(false);
        if(engineStarted){try{TProxyService.TProxyStopService();}catch(Throwable ignored){}engineStarted=false;}
        report("Error: "+t.getMessage()+(tun!=null?" • Chrome may be blocked; disconnect to restore normal traffic":""));
        if(tun==null){stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
    }
    private void cleanup(){
        if(timer!=null)timer.cancel(false);
        if(engineStarted){try{TProxyService.TProxyStopService();}catch(Throwable ignored){}engineStarted=false;}
        if(tun!=null){try{tun.close();}catch(IOException ignored){}tun=null;}
        active=null;running=false;busy=false;exit="—";
    }
    @Override public void onRevoke(){stopRequested=true;executor.execute(()->{cleanup();report("VPN permission revoked");stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();});}
    @Override public void onDestroy(){stopRequested=true;executor.execute(this::cleanup);executor.shutdown();super.onDestroy();}
}
