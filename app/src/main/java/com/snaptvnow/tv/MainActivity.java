package com.snaptvnow.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Build;
import android.content.SharedPreferences;
import android.content.Intent;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.net.VpnService;
import android.net.Uri;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.Toast;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.media3.common.MediaItem;
import androidx.media3.common.C;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.AspectRatioFrameLayout;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
  private int NAVY=0xff071729, CYAN=0xff29dce8;
  private static final int PANEL=0xff10283d, WHITE=Color.WHITE, MUTED=0xffb5c9d3;
  private int boxGeneration;
  private Runnable boxTick;
  private boolean boxBlocked;
  private static final String[] SECTIONS={"Inicio","TV en vivo","PPV HOY","Películas","Series",ExclusiveCatalog.SECTION,"Continuar viendo","Mi lista"};
  private static final String[] ICONS={"⌂","▣","★","▶","▤","✦","↻","♡"};
  private List<Catalog.Item> items=Catalog.demo();
  private XtreamClient client;
  private boolean savedSessionAvailable;
  private String loadedSection="";
  private List<Catalog.Item> exclusiveItems=new ArrayList<>();
  private boolean exclusiveLoaded,exclusiveLoading,exclusiveSeries;
  private String exclusiveQuery="",exclusiveError="";
  private XtreamClient.Group activeGroup;
  private String activeGroupSection="";
  private android.graphics.Bitmap adBitmap;
  private ImageView adView;
  private List<Advertisement.Slide> adSlides=new ArrayList<>();
  private int adIndex,adGeneration;
  private Runnable adNext;
  private TextView refreshButton;
  private boolean refreshing;
  private final Set<String> favorites=new HashSet<>();
  private final Map<String,Catalog.Item> seen=new LinkedHashMap<>();
  private final List<Catalog.Item> recentlyPlayed=new ArrayList<>();
  private SharedPreferences prefs;
  private PlaybackHistory playbackHistory;
  private VodPlaybackSession vodSession;
  private EpisodePlaybackController episodeController;
  private EpisodeEndView episodeEndView;
  private TextView nextEpisodeButton, automaticEpisodeButton;
  private List<Catalog.Item> episodeQueue=new ArrayList<>();
  private String episodeQueueSeries="";
  private XtreamClient episodeQueueClient;
  private int episodeLoadGeneration;
  private boolean resumeEpisodeEnded;
  private LinearLayout root, body;
  private ExoPlayer video;
  private NativePlaybackMetrics playbackMetrics;
  private LiveAudioDiagnostics audioDiagnostics;
  private PlaybackTransfer playbackTransfer;
  private Player.Listener playbackListener,liveTrackListener;
  private androidx.media3.exoplayer.video.VideoFrameMetadataListener liveFrameListener;
  private AdaptiveLiveBuffer adaptiveLiveBuffer;
  private boolean playerCompatibleAudio;
  private String playerAccount;
  private boolean livePlayerFailed;
  private PlayerView playerView;
  private FrameLayout playerControls;
  private final android.os.Handler controlHandler=new android.os.Handler(android.os.Looper.getMainLooper());
  private Runnable hideControls;
  private Runnable advanceTimeout;
  private Runnable countdownTick;
  private LivePlaybackRecovery liveRecovery;
  private LivePlaybackRecovery.RetryState liveRetries=new LivePlaybackRecovery.RetryState();
  private final String playbackViewerId=java.util.UUID.randomUUID().toString();
  private final LiveTransportPolicy liveTransport=new LiveTransportPolicy();
  private String liveMediaUrl;
  private CatalogCardGrid browseGrid;
  private String browseKey="",browseFocus="";
  private int browseShown,browseScroll;
  private boolean awaitingLiveRecoveryChoice;
  private boolean awaitingLiveAutoAdvance;
  private String liveAutoAdvanceStatus;
  private boolean findingOnline;
  private final java.util.Set<String> advanceVisited=new java.util.HashSet<>();
  private int advanceAttempts,advanceLimit;

  private String section="Inicio", query="";
  private Catalog.Item currentItem;
  private boolean logged,wide,playing,foreground;
  private static final int VPN_PERMISSION_REQUEST=1407;
  private EditText loginUser,loginPass;
  private TextView loginStatus;
  private VpnLocations.Config pendingVpn;
  private long resumePosition=-1;
  private boolean resumePaused;
  private View initialFocus;
  private CatalogSearch.Scope searchScope=CatalogSearch.Scope.MOVIES;
  private String searchOrigin="Inicio";
  private CatalogSearch searchIndex;
  private XtreamClient searchClient;
  private volatile int searchGeneration;
  private int searchScreenGeneration;
  private Runnable searchDebounce;
  private SearchInput searchInput;
  private PlaybackHistory.Kind continueKind=PlaybackHistory.Kind.ALL;
  private String continueFocusId="";
  private final java.util.concurrent.ExecutorService searchExecutor=java.util.concurrent.Executors.newSingleThreadExecutor();
  private AlertDialog trackDialog;
  private TrackSelectionParameters resumeTrackParameters;
  private AccountFavorites accountFavorites;
  private NativeProfileSync nativeProfile;
  private LocalHistoryRecovery historyRecovery;
  private XtreamClient historyRecoveryClient;
  private boolean historyRestoring,historyRecoveryAttempted;
  private String favoriteAccount="";
  private int profileGeneration,loginRequest,profileOpenGeneration;
  private Runnable profileTick;
  private boolean profileHydrating,openingProfileTitle,profileViewDirty;
  private Runnable afterHydration;
  private List<Catalog.Item> displayedRecent=new ArrayList<>();
  private final Map<String,Long> retryProfileAfter=new LinkedHashMap<>();
  private void bindProfile(){bindProfile(false);}
  private void bindProfile(boolean waitForCatalog){
    closeProfile();if(historyRecoveryClient!=client){historyRecovery=null;historyRecoveryAttempted=false;historyRestoring=false;}favoriteAccount=client!=null?AccountFavorites.scope(client.server(),client.username()):"demo";favorites.clear();favorites.addAll(accountFavorites.load(favoriteAccount));refreshing=waitForCatalog;
    final int generation=profileGeneration;
    nativeProfile=client==null?null:NativeProfileSync.connect(this,client,client.server(),()->runOnUiThread(()->{
      if(generation!=profileGeneration||nativeProfile==null||isFinishing()||isDestroyed())return;
      profileViewDirty|=applyProfiles();
      if(profilePage()&&foreground&&!refreshing){
        if(profileViewDirty&&!openingProfileTitle)render();
        else hydrateProfiles();
      }
    }));
    if(nativeProfile!=null){
      if(!waitForCatalog)nativeProfile.refresh();
      profileTick=new Runnable(){int ticks;public void run(){
        if(generation!=profileGeneration||nativeProfile==null)return;
        if(foreground){
          if(vodSession!=null)vodSession.saveNow();
          if(++ticks%2==0&&profilePage())nativeProfile.refresh();
        }
        controlHandler.postDelayed(this,15000);
      }};
      controlHandler.postDelayed(profileTick,15000);
    }
  }
  private void closeProfile(){exclusiveItems.clear();exclusiveLoaded=exclusiveLoading=false;exclusiveQuery=exclusiveError="";loginRequest++;profileGeneration++;cancelProfileOpen();profileHydrating=refreshing=false;displayedRecent.clear();retryProfileAfter.clear();afterHydration=null;if(profileTick!=null)controlHandler.removeCallbacks(profileTick);profileTick=null;if(nativeProfile!=null)nativeProfile.stop();nativeProfile=null;}
  private boolean profilePage(){return !playing&&(section.equals("Inicio")||section.equals("Continuar viendo")||section.equals("Mi lista"));}
  private void cancelProfileOpen(){profileOpenGeneration++;openingProfileTitle=false;}
  private void withFreshProgress(Runnable open){
    if(nativeProfile==null){open.run();return;}
    int request=++profileOpenGeneration;openingProfileTitle=true;
    Runnable ready=()->{
      if(request!=profileOpenGeneration||isFinishing()||isDestroyed())return;
      cancelProfileOpen();open.run();
    };
    // Keep local playback available on a slow or offline connection.
    controlHandler.postDelayed(ready,2000);
    nativeProfile.refresh(()->controlHandler.post(ready));
  }
  private boolean applyProfiles(){
    if(nativeProfile==null)return false;
    boolean changed=false;
    for(Catalog.Item item:seen.values())changed|=applyProfile(item);
    if(changed)accountFavorites.save(favoriteAccount,favorites);
    if(video!=null)PlayerTrackPreferences.apply(video,nativeProfile);
    return changed||!section.equals("Mi lista")&&!displayedRecent.equals(nativeProfile.resolveRecent(seen.values()));
  }
  private boolean applyProgress(Catalog.Item item){
    return nativeProfile!=null&&playbackHistory.applyRemote(playbackAccount(),item,nativeProfile.record("progress",item.profile));
  }
  private boolean applyProfile(Catalog.Item item){
    if(nativeProfile==null||item.profile==null)return false;
    boolean changed=false;
    org.json.JSONObject favorite=nativeProfile.record("favorite",item.profile);
    if(favorite!=null&&!item.id.startsWith("episode"))changed=favorite.optBoolean("deleted")?favorites.remove(item.id):favorites.add(item.id);
    if(!playing||currentItem==null||!currentItem.id.equals(item.id)){
      changed|=applyProgress(item);
      nativeProfile.progress(item,playbackHistory,playbackAccount());
    }
    return changed;
  }
  private void updateProfile(boolean catalog,boolean list){
    if(!catalog&&refreshing)return;
    if(nativeProfile==null){finishUpdate(catalog,list,true);return;}
    refreshing=true;
    if(!catalog&&profilePage()&&foreground&&!openingProfileTitle)render();
    final NativeProfileSync sync=nativeProfile;
    sync.refreshWithResult(success->runOnUiThread(()->{
      if(nativeProfile!=sync||isFinishing()||isDestroyed())return;
      if(!success){finishUpdate(catalog,list,false);return;}
      // Resolve the fresh account snapshot only after the network merge has finished.
      hydrateProfiles(list,complete->finishUpdate(catalog,list,complete));
    }));
  }
  private void finishUpdate(boolean catalog,boolean list,boolean complete){
    refreshing=false;
    if(profilePage()&&foreground&&!openingProfileTitle)render();else profileViewDirty=true;
    if(catalog)loadAdvertisement();
    if(catalog&&complete&&refreshButton!=null&&section.equals("Inicio")){
      TextView finished=refreshButton;
      finished.setText("100% actualizado");
      controlHandler.postDelayed(()->{if(refreshButton==finished&&!refreshing)finished.setText("Actualizar contenido");},2200);
    }
    String message=list?"Mi lista actualizada":"Progreso actualizado";
    if(catalog)message=nativeProfile==null?"Contenido actualizado":"Contenido y progreso actualizados";
    if(!complete)message=(catalog?"Contenido actualizado. ":"")+(list?"Mi lista sigue pendiente.":"Progreso pendiente de sincronizar.")+" Pulsa Actualizar para reintentar.";
    if(foreground&&!playing)Toast.makeText(this,message,complete?Toast.LENGTH_SHORT:Toast.LENGTH_LONG).show();
  }
  private void hydrateProfiles(){
    if(!refreshing)hydrateProfiles(section.equals("Mi lista"),null);
  }
  private void hydrateProfiles(boolean list,NativeProfileSync.RefreshResult after){
    if(nativeProfile==null||client==null)return;
    if(profileHydrating){
      // Another device may have sent a newer snapshot while this catalog was loading.
      if(after!=null)afterHydration=()->hydrateProfiles(list,after);
      else if(afterHydration==null)afterHydration=this::hydrateProfiles;
      return;
    }
    final NativeProfileSync sync=nativeProfile;final XtreamClient session=client;final int generation=profileGeneration;
    final java.util.Map<String,org.json.JSONObject> wanted=new java.util.LinkedHashMap<>();
    java.util.Set<String> known=new java.util.HashSet<>();
    for(Catalog.Item item:seen.values())if(item.profile!=null)known.add(item.profile.key()+":"+item.profile.episodeId);
    List<org.json.JSONObject> rows=sync.snapshot();
    java.util.Collections.sort(rows,(a,b)->Long.compare(b.optLong("updatedAt"),a.optLong("updatedAt")));
    int movies=0,series=0;
    for(org.json.JSONObject row:rows){
      String kind=row.optString("kind"),type=row.optString("type"),key=row.optString("key");
      if(kind.equals("progress")&&!list){
        if(row.optBoolean("deleted")&&(!row.optBoolean("completed")||!type.equals("series")))continue;
        if(type.equals("movie")&&++movies>8||type.equals("series")&&++series>8)continue;
        if(!known.contains(key+":"+row.optString("episodeId")))wanted.put(key,row);
      }else if(kind.equals("favorite")&&list&&!row.optBoolean("deleted")&&!known.contains(key+":")){
        wanted.put(key,row);
      }
    }
    if(!list)for(org.json.JSONObject row:sync.recentTitles()){
      ProfileReference ref=ProfileReference.parse(row);
      if(!known.contains(ref.key()+":"+ref.episodeId)&&!wanted.containsKey(ref.key()))wanted.put(ref.key(),row);
    }
    // Avoid downloading an entire section every 30 s for a title that has left the catalog.
    long now=android.os.SystemClock.elapsedRealtime();
    for(String key:new ArrayList<>(retryProfileAfter.keySet())){
      if(!wanted.containsKey(key)||now>=retryProfileAfter.get(key)||after!=null)retryProfileAfter.remove(key);
      else wanted.remove(key);
    }
    if(wanted.isEmpty()){if(after!=null)after.finished(true);return;}
    profileHydrating=true;
    new Thread(()->{
      List<Catalog.Item> found=new ArrayList<>();
      java.util.Set<String> missing=new java.util.HashSet<>(wanted.keySet());
      for(CatalogSearch.Scope scope:new CatalogSearch.Scope[]{CatalogSearch.Scope.MOVIES,CatalogSearch.Scope.SERIES,CatalogSearch.Scope.CHANNELS}){
        boolean needed=false;String type=scope==CatalogSearch.Scope.MOVIES?"movie":scope==CatalogSearch.Scope.SERIES?"series":"live";
        for(org.json.JSONObject row:wanted.values())if(row.optString("type").equals(type))needed=true;
        if(!needed)continue;
        try{
          for(Catalog.Item item:session.loadAll(scope)){
            if(item.profile==null||!missing.contains(item.profile.key()))continue;
            String key=item.profile.key(),episodeId=wanted.get(key).optString("episodeId");
            found.add(item);
            if(!type.equals("series")||episodeId.isEmpty()){missing.remove(key);continue;}
            try{
              for(Catalog.Item episode:session.episodes(item)){
                if(episode.profile!=null&&episode.profile.key().equals(key)&&episode.profile.episodeId.equals(episodeId)){
                  found.add(episode);missing.remove(key);break;
                }
              }
            }catch(Exception ignored){/* A missing episode must not block other titles. */}
          }
        }catch(Exception ignored){/* Retry this section on the next refresh. */}
      }
      runOnUiThread(()->{
        if(generation!=profileGeneration||client!=session||nativeProfile!=sync||isFinishing()||isDestroyed())return;
        boolean changed=false;
        for(Catalog.Item item:found){seen.put(item.id,item);changed|=applyProfile(item);}
        for(String key:missing)retryProfileAfter.put(key,android.os.SystemClock.elapsedRealtime()+120000L);
        accountFavorites.save(favoriteAccount,favorites);
        profileViewDirty|=changed||!section.equals("Mi lista")&&!displayedRecent.equals(sync.resolveRecent(seen.values()));
        // Only items actually resolved by this login enter seen. Missing entries remain retryable.
        if(after!=null)after.finished(missing.isEmpty());
        else if(!refreshing&&profileViewDirty&&profilePage()&&foreground&&!openingProfileTitle)render();
        profileHydrating=false;
        Runnable next=afterHydration;afterHydration=null;if(next!=null)next.run();
      });
    }).start();
  }
  private boolean television(){return (getResources().getConfiguration().uiMode&Configuration.UI_MODE_TYPE_MASK)==Configuration.UI_MODE_TYPE_TELEVISION||getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK);}
  private int catalogWindowWidth(){int width=getResources().getConfiguration().screenWidthDp;return width>0?width:Math.round(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density);}
  private int d(float n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
  private GradientDrawable shape(int c,int radius){GradientDrawable g=new GradientDrawable();g.setColor(c);g.setCornerRadius(d(radius));return g;}
  private GradientDrawable gradient(int first,int second,int radius){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{first,second});g.setCornerRadius(d(radius));return g;}
  private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);t.setGravity(Gravity.CENTER_VERTICAL);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
  private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
  private void gap(LinearLayout l,int height){View v=new View(this);l.addView(v,new LinearLayout.LayoutParams(1,d(height)));}
  private TextView action(String label,Runnable task){TextView v=text(label,15,WHITE,true);v.setGravity(Gravity.CENTER);v.setPadding(d(12),d(7),d(12),d(7));v.setBackground(shape(PANEL,12));v.setFocusable(true);v.setOnClickListener(w->task.run());v.setOnFocusChangeListener((w,focus)->{v.setBackground(focus?gradient(CYAN,0xff10abce,12):shape(PANEL,12));v.setTextColor(focus?NAVY:WHITE);v.setScaleX(focus?1.025f:1f);v.setScaleY(focus?1.025f:1f);});return v;}
  private void title(String s){body.addView(text(s,wide?25:22,WHITE,true));gap(body,12);}
  @Override public void onCreate(Bundle b){
    super.onCreate(b);CrashDiagnostics.install(this);BoxPanel.initialize(this);if(BoxPanel.enabled){NAVY=BoxPanel.background();CYAN=BoxPanel.accent();}prefs=getSharedPreferences("demo",MODE_PRIVATE);liveTransport.attach(getSharedPreferences("live_transport_v2",MODE_PRIVATE));playbackHistory=new PlaybackHistory(this);accountFavorites=new AccountFavorites(this);VpnTunnel.initialize(this);
    final String previousCrash=CrashDiagnostics.consume(this);
    TextView loading=text(BoxPanel.name()+"\nConectando…",23,CYAN,true);
    loading.setGravity(Gravity.CENTER);loading.setBackgroundColor(NAVY);setContentView(loading);
    new Thread(()->{
      List<String> servers=null;String error=null,recoveryMessage=null;XtreamClient restored=null;
      final XtreamClient saved=SessionStore.restore(this);
      try{
        servers=AppConfig.load(this);
        XtreamClient.SERVER=AppConfig.lastWorking(this,servers);
        SessionRecovery.Result recovery=SessionRecovery.reconnect(saved,servers,
          (account,enabledServers)->account.reconnect(enabledServers),
          verified->SessionStore.save(this,verified));
        restored=recovery.client;recoveryMessage=recovery.message;
        if(restored!=null)AppConfig.rememberWorking(this,restored.server());
        else XtreamClient.SERVER=servers.get(0);
      }catch(Exception e){error=e.getMessage();}
      final XtreamClient resolved=restored;final String problem=error,connectionNotice=recoveryMessage;
      runOnUiThread(()->{
        if(isFinishing()||isDestroyed())return;
        if(BoxPanel.enabled){NAVY=BoxPanel.background();CYAN=BoxPanel.accent();if(problem!=null||!BoxPanel.authorized()){showBoxBlocked();return;}}
        savedSessionAvailable=saved!=null;client=resolved;logged=client!=null;if(client!=null)XtreamClient.SERVER=client.server();bindProfile();prepareHistoryRecovery(saved,client);
        if(logged)items=new ArrayList<>();
        for(Catalog.Item i:items)seen.put(i.id,i);
        render();
        if(previousCrash!=null)showCrashDiagnostics(previousCrash,true);
        UpdateChecker.check(this);
        if(client!=null)checkDirectMessage();
        loadAdvertisement();
        if(connectionNotice!=null)new AlertDialog.Builder(this).setTitle(client==null?"Reconectar cuenta guardada":"Aviso de acceso")
          .setMessage(connectionNotice).setPositiveButton("Reintentar",(dialog,which)->recreate())
          .setNegativeButton("Cerrar",null).show();
        if(problem!=null)new AlertDialog.Builder(this).setTitle("Sin configuración")
          .setMessage(problem).setPositiveButton("Reintentar",(dialog,which)->recreate())
          .setNegativeButton("Demostración",null).show();
      });
    }).start();
  }
  private void render(){
    cancelProfileOpen();
    profileViewDirty=false;
    if(BoxPanel.enabled&&!BoxPanel.authorized()){showBoxBlocked();return;}
    boxBlocked=false;if(BoxPanel.enabled){NAVY=BoxPanel.background();CYAN=BoxPanel.accent();}
    if(searchInput!=null){searchInput.leaveEditor();searchInput=null;}
    searchGeneration++;searchScreenGeneration++;
    if(searchDebounce!=null){controlHandler.removeCallbacks(searchDebounce);searchDebounce=null;}
    if(adNext!=null){controlHandler.removeCallbacks(adNext);adNext=null;}adView=null;
    findingOnline=false;advanceVisited.clear();awaitingLiveAutoAdvance=false;awaitingLiveRecoveryChoice=false;releaseVideo();playing=false;wide=television()||(!logged&&getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE);
    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);getWindow().getDecorView().setSystemUiVisibility(0);
    browseGrid=null;root=col();root.setBackgroundColor(NAVY);
    if(Build.VERSION.SDK_INT>=30){
      getWindow().setDecorFitsSystemWindows(false);
      root.setOnApplyWindowInsetsListener((view,insets)->{
        android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        view.setPadding(safe.left,safe.top,safe.right,safe.bottom);return insets;
      });
    }
    if(BoxPanel.enabled){ImageView backdrop=new ImageView(this);if(BoxPanel.applyArtwork(backdrop,"background")){FrameLayout canvas=new FrameLayout(this);canvas.setBackgroundColor(NAVY);canvas.addView(backdrop,new FrameLayout.LayoutParams(-1,-1));View veil=new View(this);veil.setBackgroundColor(0xc407101b);canvas.addView(veil,new FrameLayout.LayoutParams(-1,-1));root.setBackgroundColor(Color.TRANSPARENT);canvas.addView(root,new FrameLayout.LayoutParams(-1,-1));setContentView(canvas);}else setContentView(root);}else setContentView(root);if(!logged){login();return;}initialFocus=null;
    if(wide&&BoxPanel.enabled&&!BoxPanel.sidebar()){
      LinearLayout header=new LinearLayout(this);header.setPadding(d(18),d(10),d(18),d(8));header.setGravity(Gravity.CENTER_VERTICAL);brand(header,23);root.addView(header,new LinearLayout.LayoutParams(-1,d(64)));
      HorizontalScrollView menu=new HorizontalScrollView(this);menu.setHorizontalScrollBarEnabled(false);LinearLayout links=new LinearLayout(this);navigation(links,true);menu.addView(links);header.addView(menu,new LinearLayout.LayoutParams(0,-1,1));
      LinearLayout main=col();main.setPadding(d(24),d(10),d(24),d(8));root.addView(main,new LinearLayout.LayoutParams(-1,0,1));content(main);
    }else if(wide){
      LinearLayout shell=new LinearLayout(this);root.addView(shell,new LinearLayout.LayoutParams(-1,-1));
      LinearLayout rail=col();rail.setPadding(d(14),d(22),d(12),d(12));rail.setBackgroundColor(0xff091d32);
      shell.addView(rail,new LinearLayout.LayoutParams(d(192),-1));brand(rail,24);gap(rail,18);
      ScrollView railScroll=new ScrollView(this);rail.addView(railScroll);LinearLayout railItems=col();railScroll.addView(railItems);navigation(railItems,false);
      LinearLayout main=col();main.setPadding(d(20),d(16),d(20),d(8));shell.addView(main,new LinearLayout.LayoutParams(0,-1,1));content(main);
    }else{
      LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(d(18),d(10),d(12),d(6));root.addView(header,new LinearLayout.LayoutParams(-1,d(59)));
      brand(header,22);View spacer=new View(this);header.addView(spacer,new LinearLayout.LayoutParams(0,1,1));
      TextView find=action("⌕",this::openSearch);header.addView(find,new LinearLayout.LayoutParams(d(42),d(42)));
      TextView profile=action("◎",()->{section="Cuenta";render();});LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(d(42),d(42));pp.leftMargin=d(8);header.addView(profile,pp);
      LinearLayout main=col();main.setPadding(d(14),d(6),d(14),d(4));root.addView(main,new LinearLayout.LayoutParams(-1,0,1));content(main);
      mobileNavigation();
    }
    if(initialFocus!=null&&wide)initialFocus.requestFocus();
    if(section.equals("Inicio"))scheduleAdvertisement();
  }
  private void mobileNavigation(){
    LinearLayout bar=new LinearLayout(this);bar.setPadding(d(6),d(4),d(6),d(7));bar.setBackgroundColor(0xff071421);root.addView(bar,new LinearLayout.LayoutParams(-1,d(68)));
    String[] names={"Inicio","TV en vivo","Mi lista"};String[] icons={"⌂","▣","♡"};
    for(int n=0;n<names.length;n++){
      final String target=names[n];TextView button=action(icons[n]+"\n"+target,()->{section=target;render();});button.setTextSize(11);
      button.setBackground(target.equals(section)?gradient(0xff12546a,0xff0a253a,12):shape(0xff071421,12));
      button.setTextColor(target.equals(section)?CYAN:MUTED);
      LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.setMargins(d(2),0,d(2),0);bar.addView(button,lp);
    }
  }
  private void releaseNativePlayback(){if(nativeProfile!=null&&playbackTransfer!=null)nativeProfile.releasePlayback(playbackTransfer.qualityTicket());playbackTransfer=null;}
  private void releaseVideo(){releaseVideo(false);}
  private void releaseVideo(boolean reuse){if(video!=null){if(playbackListener!=null)video.removeListener(playbackListener);if(liveTrackListener!=null)video.removeListener(liveTrackListener);if(liveFrameListener!=null)video.clearVideoFrameMetadataListener(liveFrameListener);}playbackListener=liveTrackListener=null;liveFrameListener=null;releaseNativePlayback();if(audioDiagnostics!=null){audioDiagnostics.close();audioDiagnostics=null;}if(playbackMetrics!=null){playbackMetrics.close();playbackMetrics=null;}episodeLoadGeneration++;if(episodeController!=null){episodeController.close();episodeController=null;}episodeEndView=null;nextEpisodeButton=null;automaticEpisodeButton=null;if(trackDialog!=null){trackDialog.setOnDismissListener(null);trackDialog.dismiss();trackDialog=null;}if(vodSession!=null){vodSession.close();vodSession=null;}if(hideControls!=null){controlHandler.removeCallbacks(hideControls);hideControls=null;}if(advanceTimeout!=null){controlHandler.removeCallbacks(advanceTimeout);advanceTimeout=null;}if(countdownTick!=null){controlHandler.removeCallbacks(countdownTick);countdownTick=null;}if(liveRecovery!=null){liveRecovery.close();liveRecovery=null;}playerControls=null;if(playerView!=null){playerView.setPlayer(null);playerView=null;}if(video!=null){if(reuse){video.stop();video.clearMediaItems();playbackTransfer=new PlaybackTransfer();}else{video.release();video=null;adaptiveLiveBuffer=null;}}}
  private void brand(LinearLayout holder,int size){
    if(BoxPanel.enabled){ImageView logo=new ImageView(this);logo.setContentDescription("Logo de "+BoxPanel.name());logo.setScaleType(ImageView.ScaleType.FIT_CENTER);logo.setImageResource(R.drawable.snaptvnow_icon);android.graphics.Bitmap bitmap=BoxPanel.embeddedLogo();if(bitmap!=null)logo.setImageBitmap(bitmap);else if(!BoxPanel.brand().optString("logo","").isEmpty())Artwork.into(logo,BoxPanel.asset("logo"));holder.addView(logo,new LinearLayout.LayoutParams(d(42),d(42)));}
    TextView t=text(BoxPanel.name(),size,CYAN,true);t.setMaxLines(2);t.setEllipsize(TextUtils.TruncateAt.END);t.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD_ITALIC));holder.addView(t,new LinearLayout.LayoutParams(BoxPanel.enabled?d(170):-2,-2));
  }
  private void navigation(LinearLayout holder,boolean horizontal){for(int i=0;i<SECTIONS.length;i++){String s=SECTIONS[i];if(BoxPanel.enabled&&s.equals(ExclusiveCatalog.SECTION))continue;String label=ICONS[i]+"  "+s;TextView t=action(label,()->{section=s;render();});t.setTextSize(horizontal?13:14);t.setGravity(horizontal?Gravity.CENTER:Gravity.CENTER_VERTICAL);if(s.equals(section)){t.setBackground(gradient(0xff106580,0xff0b354e,12));t.setTextColor(CYAN);}LinearLayout.LayoutParams lp=horizontal?new LinearLayout.LayoutParams(d(105),d(46)):new LinearLayout.LayoutParams(-1,d(49));lp.setMargins(0,0,horizontal?d(5):0,horizontal?0:d(4));holder.addView(t,lp);if(s.equals(section))initialFocus=t;}}
  private void content(LinearLayout holder){
    if(wide){LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);holder.addView(top);
      TextView page=text(section,22,WHITE,true);top.addView(page,new LinearLayout.LayoutParams(0,d(40),1));
      top.addView(action("⌕",this::openSearch),new LinearLayout.LayoutParams(d(48),d(40)));
      TextView accountButton=action("◎",()->{section="Cuenta";render();});top.addView(accountButton,new LinearLayout.LayoutParams(d(48),d(40)));gap(holder,8);}
    ScrollView sc=new ScrollView(this);sc.setFillViewport(true);holder.addView(sc,new LinearLayout.LayoutParams(-1,0,1));body=col();sc.addView(body);
    switch(section){case "Inicio":home();break;case "Explorar":explore();break;case "PPV HOY":sports();break;
      case "Cuenta":account();break;case ExclusiveCatalog.SECTION:exclusivePage();break;
      case "Buscar":search();break;case "Continuar viendo":continueWatching(false);break;case "Mi lista":favoritesPage();break;
      default:continueSectionPreview();if(client!=null&&!section.equals(loadedSection))categoryPicker();else catalog();}
  }
  private void login(){
    ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
    LinearLayout panel=col();panel.setPadding(d(24),d(28),d(24),d(24));scroll.addView(panel);
    FrameLayout splash=new FrameLayout(this);if(BoxPanel.enabled)splash.addView(new BoxPanelHomeView.Scene(this,BoxPanel.design(),BoxPanel.style().optString("wallpaper","aurora")),new FrameLayout.LayoutParams(-1,-1));else splash.setBackgroundResource(R.drawable.entertainment_hero);panel.addView(splash,new LinearLayout.LayoutParams(-1,d(wide?160:230)));if(BoxPanel.enabled){ImageView cover=new ImageView(this);if(BoxPanel.applyArtwork(cover,"login")||BoxPanel.applyArtwork(cover,"background"))splash.addView(cover,new FrameLayout.LayoutParams(-1,-1));}
    LinearLayout heading=col();heading.setPadding(d(15),d(15),d(15),d(12));heading.setBackground(gradient(0xdd071729,0x55071729,12));splash.addView(heading,new FrameLayout.LayoutParams(-1,-1));
    brand(heading,wide?31:30);gap(heading,30);heading.addView(text("Acceso de clientes",24,WHITE,true));
    if(savedSessionAvailable){gap(panel,14);panel.addView(action("Reconectar cuenta guardada",this::recreate),new LinearLayout.LayoutParams(wide?d(350):-1,d(54)));}
    gap(panel,22);
    EditText user=new EditText(this);user.setSingleLine(true);user.setHint("Usuario de la línea");user.setTextColor(WHITE);user.setHintTextColor(MUTED);user.setBackground(shape(PANEL,12));user.setPadding(d(16),0,d(16),0);panel.addView(user,new LinearLayout.LayoutParams(wide?d(350):-1,d(55)));
    gap(panel,10);EditText pass=new EditText(this);pass.setSingleLine(true);pass.setInputType(129);pass.setHint("Contraseña de la línea");pass.setTextColor(WHITE);pass.setHintTextColor(MUTED);pass.setBackground(shape(PANEL,12));pass.setPadding(d(16),0,d(16),0);panel.addView(pass,new LinearLayout.LayoutParams(wide?d(350):-1,d(55)));
    loginUser=user;loginPass=pass;
    gap(panel,15);TextView enter=action("Entrar",()->{
      String u=user.getText().toString().trim(),p=pass.getText().toString();if(u.isEmpty()||p.isEmpty()){Toast.makeText(this,"Escribe usuario y contraseña",Toast.LENGTH_SHORT).show();return;}
      enterLine(u,p);
    });enter.setBackground(gradient(CYAN,0xff0fb5cd,12));enter.setTextColor(NAVY);panel.addView(enter,new LinearLayout.LayoutParams(wide?d(350):-1,d(54)));
    loginStatus=text("",13,MUTED,false);loginStatus.setVisibility(View.GONE);panel.addView(loginStatus);
    if(!BoxPanel.enabled){gap(panel,14);TextView vpn=action("VPN",this::openVpn);panel.addView(vpn,new LinearLayout.LayoutParams(wide?d(350):-1,d(48)));}
    if(VpnTunnel.isConnected()){gap(panel,8);panel.addView(action("Desconectar VPN",this::disconnectVpn),new LinearLayout.LayoutParams(wide?d(350):-1,d(48)));}
    gap(panel,9);panel.addView(text("Tu sesión se guarda cifrada en este dispositivo hasta que cierres sesión.",13,MUTED,false));
  }
  private void openVpn(){
    if(BoxPanel.enabled)return;
    String u=client!=null?client.username():loginUser!=null?loginUser.getText().toString().trim():"";
    String p=client!=null?client.password():loginPass!=null?loginPass.getText().toString():"";
    if(u.isEmpty()||p.isEmpty()){
      new AlertDialog.Builder(this).setTitle("VPN").setMessage("Introduce el usuario y la contraseña de tu línea para cargar los países disponibles.").setPositiveButton("Aceptar",null).show();return;
    }
    new Thread(()->{try{
      List<VpnLocations.Location> locations=VpnLocations.load();
      runOnUiThread(()->{
        if(isFinishing()||isDestroyed())return;
        if(locations.isEmpty()){new AlertDialog.Builder(this).setTitle("VPN").setMessage("No hay países VPN habilitados en el panel.").setPositiveButton("Aceptar",null).show();return;}
        String[] labels=new String[locations.size()];
        for(int i=0;i<locations.size();i++)labels[i]=locations.get(i).label();
        new AlertDialog.Builder(this).setTitle("Elegir VPN").setItems(labels,(dialog,which)->connectVpn(locations.get(which),u,p))
          .setNegativeButton("Cerrar",null).show();
      });
    }catch(Exception error){runOnUiThread(()->{
      if(!isFinishing()&&!isDestroyed())new AlertDialog.Builder(this).setTitle("VPN").setMessage(error.getMessage()).setPositiveButton("Aceptar",null).show();
    });}}).start();
  }
  private void connectVpn(VpnLocations.Location location,String username,String password){
    Toast.makeText(this,"Preparando "+location.country+"…",Toast.LENGTH_SHORT).show();
    new Thread(()->{try{
      VpnLocations.Config config=VpnLocations.config(location,username,password);
      runOnUiThread(()->{
        if(isFinishing()||isDestroyed())return;
        pendingVpn=config;
        Intent consent=VpnService.prepare(this);
        if(consent!=null)startActivityForResult(consent,VPN_PERMISSION_REQUEST);
        else startPendingVpn();
      });
    }catch(Exception error){showVpnError(error.getMessage());}}).start();
  }
  @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
    super.onActivityResult(requestCode,resultCode,data);
    if(requestCode==VPN_PERMISSION_REQUEST){
      if(resultCode==RESULT_OK)startPendingVpn();
      else {pendingVpn=null;showVpnError("Android no autorizó el túnel VPN.");}
    }
  }
  private void startPendingVpn(){
    VpnLocations.Config config=pendingVpn;pendingVpn=null;
    if(config==null)return;
    Toast.makeText(this,"Conectando VPN…",Toast.LENGTH_LONG).show();
    new Thread(()->{
      try{VpnTunnel.start(this,config);}
      catch(Exception e){CrashDiagnostics.finished(this);showVpnError(e.getMessage());}
    },"vpn-start").start();
  }
  private void showVpnError(String message){runOnUiThread(()->{
    if(!isFinishing()&&!isDestroyed())new AlertDialog.Builder(this).setTitle("VPN")
      .setMessage(message==null?"No se pudo iniciar la VPN.":message).setPositiveButton("Aceptar",null).show();
  });}
  private void disconnectVpn(){
    if(VpnTunnel.disconnect(this))Toast.makeText(this,"Desconectando VPN…",Toast.LENGTH_SHORT).show();
    else showVpnError("No hay un túnel VPN activo.");
  }
  private void enterLine(String u,String p){
    final int request=++loginRequest;
    if(loginStatus!=null){loginStatus.setText("Obteniendo servidores…");loginStatus.setVisibility(View.VISIBLE);}
    new Thread(()->{try{
      List<String> servers=AppConfig.load(this);XtreamClient connected=XtreamClient.loginAny(servers,u,p,(number,total)->runOnUiThread(()->{
        if(request==loginRequest&&!isFinishing()&&!isDestroyed()&&loginStatus!=null){loginStatus.setText("Probando servidor "+number+" de "+total+"…");loginStatus.setVisibility(View.VISIBLE);}
      }));
      runOnUiThread(()->{if(request!=loginRequest||isFinishing()||isDestroyed())return;try{
        SessionStore.save(this,connected);AppConfig.rememberWorking(this,connected.server());XtreamClient.SERVER=connected.server();
        savedSessionAvailable=true;client=connected;seen.clear();recentlyPlayed.clear();bindProfile();items=new ArrayList<>();loadedSection="";activeGroup=null;activeGroupSection="";logged=true;section="Inicio";render();checkDirectMessage();loadAdvertisement();
      }catch(Exception e){new AlertDialog.Builder(this).setTitle("No se pudo guardar la sesión").setMessage("Vuelve a iniciar sesión.").setPositiveButton("Aceptar",null).show();}});
    }catch(Exception e){runOnUiThread(()->{if(request!=loginRequest||isFinishing()||isDestroyed())return;if(loginStatus!=null)loginStatus.setVisibility(View.GONE);new AlertDialog.Builder(this).setTitle("No se pudo conectar").setMessage(e.getMessage()).setPositiveButton("Aceptar",null).show();});}}).start();
  }
  private void checkDirectMessage(){
    if(BoxPanel.enabled)return;
    final XtreamClient session=client;if(session==null)return;
    new Thread(()->{try{
      org.json.JSONObject message=DirectMessages.request(session,"list",0).optJSONObject("message");
      if(message==null)return;
      runOnUiThread(()->{if(client!=session||isFinishing()||isDestroyed())return;
        int id=message.optInt("id",0);if(id<=0)return;
        new AlertDialog.Builder(this).setTitle(message.optString("title","Mensaje directo"))
          .setMessage(message.optString("body",""))
          .setPositiveButton("OK",(dialog,which)->respondDirect(session,id,false))
          .setNegativeButton("Cancelar el servicio",(dialog,which)->
            new AlertDialog.Builder(this).setTitle("Cancelar el servicio")
              .setMessage("Se enviará tu solicitud al administrador y se cerrará la app. ¿Continuar?")
              .setNegativeButton("Volver",(d,w)->checkDirectMessage())
              .setPositiveButton("Confirmar",(d,w)->respondDirect(session,id,true)).show())
          .setCancelable(false).show();
      });
    }catch(Exception ignored){} }).start();
  }
  private void respondDirect(XtreamClient session,int id,boolean cancel){
    new Thread(()->{try{
      DirectMessages.request(session,cancel?"cancel":"ok",id);
      runOnUiThread(()->{if(cancel){closeProfile();SessionStore.clear(this);favorites.clear();client=null;logged=false;finishAndRemoveTask();}else checkDirectMessage();});
    }catch(Exception e){runOnUiThread(()->new AlertDialog.Builder(this).setTitle("No se pudo registrar la respuesta")
      .setMessage("Revisa tu conexión y vuelve a intentarlo.")
      .setPositiveButton("Reintentar",(d,w)->respondDirect(session,id,cancel)).show());}}).start();
  }
  private void displayAdvertisement(android.graphics.Bitmap picture){
    adBitmap=picture;if(adView!=null)adView.setImageBitmap(picture);
  }
  private void scheduleAdvertisement(){
    if(adNext!=null)controlHandler.removeCallbacks(adNext);adNext=null;
    if(!foreground||isFinishing()||isDestroyed()||!section.equals("Inicio")||adSlides.size()<2)return;
    int generation=adGeneration;
    adNext=()->{
      if(generation!=adGeneration||!foreground||isFinishing()||isDestroyed()||!section.equals("Inicio"))return;
      adIndex=(adIndex+1)%adSlides.size();Advertisement.Slide slide=adSlides.get(adIndex);
      new Thread(()->{android.graphics.Bitmap picture=null;try{picture=Advertisement.image(slide);}catch(Exception ignored){}
        final android.graphics.Bitmap ready=picture;
        runOnUiThread(()->{if(generation!=adGeneration||!foreground||isFinishing()||isDestroyed()||!section.equals("Inicio"))return;
          if(ready!=null)displayAdvertisement(ready);scheduleAdvertisement();});}).start();
    };
    controlHandler.postDelayed(adNext,adSlides.get(adIndex).seconds*1000L);
  }
  @Override protected void onPause(){
    foreground=false;
    boxGeneration++;if(boxTick!=null)controlHandler.removeCallbacks(boxTick);boxTick=null;
    if(adNext!=null){controlHandler.removeCallbacks(adNext);adNext=null;}
    if(vodSession!=null)vodSession.saveNow();
    super.onPause();
  }
  @Override protected void onResume(){
    super.onResume();foreground=true;
    watchBox();
    UpdateChecker.check(this);if(nativeProfile!=null)nativeProfile.refresh();
    if(profileViewDirty&&profilePage()&&!openingProfileTitle)render();
    if(logged&&section.equals("Inicio"))scheduleAdvertisement();
  }
  private void loadAdvertisement(){
    int generation=++adGeneration;
    new Thread(()->{try{
      List<Advertisement.Slide> slides=Advertisement.playlist();
      android.graphics.Bitmap picture=slides.isEmpty()?null:Advertisement.image(slides.get(0));
      runOnUiThread(()->{if(generation!=adGeneration||isFinishing()||isDestroyed())return;adSlides=slides;adIndex=0;
        displayAdvertisement(picture);scheduleAdvertisement();});
    }catch(Exception ignored){} }).start();
  }
  private void refreshContent(){
    if(refreshing)return;
    if(client==null){loadAdvertisement();Toast.makeText(this,"Conecta una línea para actualizar contenido",Toast.LENGTH_LONG).show();return;}
    refreshing=true;if(refreshButton!=null)refreshButton.setText("Actualizando…");
    final XtreamClient session=client;final int generation=profileGeneration;final XtreamClient.Group group=activeGroup;final String category=activeGroupSection;
    new Thread(()->{try{
      List<String> servers=AppConfig.load(this);XtreamClient connected=session.reconnect(servers);
      runOnUiThread(()->{
        if(client!=session||generation!=profileGeneration||isFinishing()||isDestroyed())return;
        try{SessionStore.save(this,connected);}catch(Exception e){refreshing=false;if(refreshButton!=null)refreshButton.setText("Actualizar contenido");Toast.makeText(this,"No se pudo guardar la sesión actualizada.",Toast.LENGTH_LONG).show();return;}
        boolean moved=!java.util.Objects.equals(session.server(),connected.server());
        AppConfig.rememberWorking(this,connected.server());XtreamClient.SERVER=connected.server();client=connected;bindProfile(true);prepareHistoryRecovery(session,connected);
        searchIndex=null;searchClient=null;
        if(moved){items=new ArrayList<>();seen.clear();recentlyPlayed.clear();activeGroup=null;activeGroupSection="";loadedSection="";if(!playing)render();}
        // Persist the validated destination before loading its catalog. A slow
        // category must never put this account back on its deleted CCF line.
        refreshConnectedContent(connected,profileGeneration,group,category,moved);
      });
    }catch(Exception e){runOnUiThread(()->{if(client!=session||generation!=profileGeneration||isFinishing()||isDestroyed())return;refreshing=false;if(refreshButton!=null)refreshButton.setText("Actualizar contenido");new AlertDialog.Builder(this).setTitle("No se pudo actualizar").setMessage(e.getMessage()).setPositiveButton("Aceptar",null).show();});}}).start();
  }
  private void refreshConnectedContent(XtreamClient connected,int generation,XtreamClient.Group group,String category,boolean moved){
    new Thread(()->{try{
      XtreamClient.Group matched=null;
      if(group!=null&&!category.isEmpty())for(XtreamClient.Group candidate:connected.categories(category))
        if(candidate.name.equalsIgnoreCase(group.name)){matched=candidate;break;}
      List<Catalog.Item> updated=matched!=null?connected.loadCategory(category,matched.id,matched.name):new ArrayList<>();final XtreamClient.Group newGroup=matched;
      runOnUiThread(()->{if(client!=connected||generation!=profileGeneration||isFinishing()||isDestroyed())return;
        items=updated;seen.clear();recentlyPlayed.clear();for(Catalog.Item item:updated)seen.put(item.id,item);
        activeGroup=newGroup;activeGroupSection=newGroup==null?"":category;loadedSection=newGroup==null?"":category;
        updateProfile(true,false);
      });
    }catch(Exception error){runOnUiThread(()->{if(client!=connected||generation!=profileGeneration||isFinishing()||isDestroyed())return;
      refreshing=false;if(nativeProfile!=null)nativeProfile.refresh();if(!playing)render();loadAdvertisement();new AlertDialog.Builder(this).setTitle("Contenido pendiente").setMessage(moved?"Tu conexión se actualizó. No se pudo cargar el contenido; pulsa Actualizar contenido para reintentar.":"No se pudo cargar el contenido. Tu sesión se conserva; pulsa Actualizar contenido para reintentar.").setPositiveButton("Aceptar",null).show();
    });}}).start();
  }
  private void hero(String headline,String sub,Runnable target){
    FrameLayout frame=new FrameLayout(this);frame.setBackgroundResource(R.drawable.entertainment_hero);frame.setClipToOutline(true);body.addView(frame,new LinearLayout.LayoutParams(-1,d(wide?230:260)));
    if(section.equals("Inicio")){
      FrameLayout imageArea=new FrameLayout(this);imageArea.setBackgroundColor(0xff091927);
      FrameLayout.LayoutParams adParams=new FrameLayout.LayoutParams(d(180),-1,Gravity.RIGHT);frame.addView(imageArea,adParams);
      adView=new ImageView(this);adView.setScaleType(ImageView.ScaleType.FIT_CENTER);
      imageArea.addView(adView,new FrameLayout.LayoutParams(-1,-1));displayAdvertisement(adBitmap);
      frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,oright,ob)->{
        FrameLayout.LayoutParams params=(FrameLayout.LayoutParams)imageArea.getLayoutParams();int width=(r-l)/2;
        if(params.width!=width){params.width=width;imageArea.setLayoutParams(params);}
      });
    }
    LinearLayout overlay=col();overlay.setPadding(d(16),d(12),d(12),d(10));overlay.setBackground(gradient(0xdd061525,0x55061525,13));
    frame.addView(overlay,new FrameLayout.LayoutParams(section.equals("Inicio")?d(180):-1,-1,Gravity.LEFT));
    if(section.equals("Inicio"))frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,oright,ob)->{
      FrameLayout.LayoutParams params=(FrameLayout.LayoutParams)overlay.getLayoutParams();int width=(r-l)/2;
      if(params.width!=width){params.width=width;overlay.setLayoutParams(params);}
    });
    overlay.addView(text(BoxPanel.name()+(client==null?"  ·  DEMO":"  ·  TU ENTRETENIMIENTO"),wide?11:12,CYAN,true));gap(overlay,8);
    overlay.addView(text(headline,wide?22:18,WHITE,true));gap(overlay,4);overlay.addView(text(sub,12,WHITE,false));gap(overlay,8);
    TextView button=action(section.equals("Inicio")?(refreshing?"Actualizando…":"Actualizar contenido"): "Ver canales  ›",target);if(section.equals("Inicio"))refreshButton=button;button.setBackground(gradient(CYAN,0xff12a9c6,12));button.setTextColor(NAVY);
    int availableWidth=getResources().getDisplayMetrics().widthPixels-(wide?d(192+40):d(28));
    int buttonWidth=section.equals("Inicio")?Math.max(d(105),Math.min(d(175),availableWidth/2-d(28))):d(165);
    button.setTextSize(buttonWidth<d(150)?11:13);
    overlay.addView(button,new LinearLayout.LayoutParams(buttonWidth,d(38)));
  }
  private void home(){
    if(BoxPanel.enabled){
      BoxPanelHomeView home=new BoxPanelHomeView(this,wide,items,target->{section=target;render();},this::openItem);body.addView(home,new LinearLayout.LayoutParams(-1,-2));adView=home.advertisement;displayAdvertisement(adBitmap);gap(body,12);body.addView(action(refreshing?"Actualizando…":"↻ Actualizar contenido",this::refreshContent),new LinearLayout.LayoutParams(-1,d(48)));gap(body,18);continueWatching(true);return;
    }
    hero("Todo tu entretenimiento","TV en vivo, películas y series en un solo lugar",this::refreshContent);gap(body,18);
    title("Elige qué ver");if(BoxPanel.enabled)cards(new String[]{"TV en vivo","Películas","Series"},new String[]{"▣","▶","▤"},new int[]{CYAN,0xff315973,0xff57416e});else body.addView(new HomeCategoryGrid(this,wide,this::categoryTile),new LinearLayout.LayoutParams(-1,-2));
    gap(body,18);continueWatching(true);
    if(!items.isEmpty()){gap(body,18);title(client==null?"Vista previa":"De tu última categoría");catalogRow(items.subList(0,Math.min(12,items.size())));}
    gap(body,12);body.addView(text(client==null?"Vista de demostración. Conecta una línea para consultar su catálogo.":"Explora las categorías de tu línea para ver canales y títulos disponibles.",13,MUTED,false));
  }
  private void exclusivePage(){
    title("EXCLUSIVO DE SNAPTV");body.addView(text("Nuestra selección de películas y series",14,MUTED,false));gap(body,12);
    if(client==null||!ProfileReference.managed(client.server())){body.addView(text("Conecta tu línea de SNAPTVNOW para consultar esta selección.",16,MUTED,false));return;}
    LinearLayout tabs=new LinearLayout(this);body.addView(tabs);
    for(int i=0;i<2;i++){final boolean series=i==1;TextView tab=action(series?"Series":"Películas",()->{exclusiveSeries=series;render();});if(series==exclusiveSeries){tab.setTextColor(NAVY);tab.setBackground(gradient(CYAN,0xff12a9c6,12));}LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,d(46),1);lp.setMargins(0,0,d(6),0);tabs.addView(tab,lp);}
    gap(body,12);LinearLayout searchRow=new LinearLayout(this);body.addView(searchRow);SearchInput input=new SearchInput(this);input.setTextColor(WHITE);input.setHintTextColor(MUTED);input.setHint("Buscar en exclusivos");input.setBackground(shape(PANEL,12));input.setPadding(d(14),0,d(14),0);input.setText(exclusiveQuery);searchRow.addView(input,new LinearLayout.LayoutParams(0,d(48),1));TextView search=action("Buscar",()->{});searchRow.addView(search,new LinearLayout.LayoutParams(d(90),d(48)));gap(body,10);
    TextView refresh=action("Actualizar selección",()->{if(exclusiveLoading)return;exclusiveLoaded=false;exclusiveError="";render();});body.addView(refresh,new LinearLayout.LayoutParams(d(210),d(44)));gap(body,12);
    TextView status=text("",14,MUTED,false);body.addView(status);LinearLayout results=col();body.addView(results,new LinearLayout.LayoutParams(-1,-2));
    Runnable filter=()->{results.removeAllViews();List<Catalog.Item> matches=new ArrayList<>();String query=exclusiveNormalize(exclusiveQuery);for(Catalog.Item item:exclusiveItems)if(item.id.startsWith(exclusiveSeries?"series":"movie")&&exclusiveNormalize(item.title).contains(query))matches.add(item);
      status.setText(exclusiveLoading?"Cargando selección…":!exclusiveError.isEmpty()?exclusiveError:matches.size()+" títulos");
      if(matches.isEmpty()&&exclusiveLoaded)results.addView(text(exclusiveQuery.isEmpty()?"Todavía no hay títulos en esta sección.":"No hay títulos con esa búsqueda.",16,MUTED,false));
      if(!matches.isEmpty())results.addView(new CatalogCardGrid(this,matches,television(),catalogWindowWidth(),item->poster(item,PANEL,false)),new LinearLayout.LayoutParams(-1,-2));
    };
    input.bind(search,()->{exclusiveQuery=input.getText().toString();filter.run();});input.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){exclusiveQuery=s.toString();filter.run();}public void afterTextChanged(android.text.Editable e){}});
    if(!exclusiveLoaded&&!exclusiveLoading){exclusiveLoading=true;loadExclusives();}filter.run();
  }
  private static String exclusiveNormalize(String value){return java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);}
  private void loadExclusives(){
    final XtreamClient session=client;final int generation=profileGeneration;
    new Thread(()->{List<Catalog.Item> found=null;try{found=session.exclusives();}catch(Exception ignored){}final List<Catalog.Item> loaded=found;
      runOnUiThread(()->{if(client!=session||generation!=profileGeneration||isFinishing()||isDestroyed())return;exclusiveLoading=false;exclusiveLoaded=true;exclusiveError=loaded==null?"No se pudo cargar la selección. Pulsa Actualizar para reintentar.":"";if(loaded!=null){exclusiveItems=new ArrayList<>(loaded);for(Catalog.Item item:loaded){seen.put(item.id,item);applyProfile(item);}accountFavorites.save(favoriteAccount,favorites);}if(!playing&&section.equals(ExclusiveCatalog.SECTION))render();});
    }).start();
  }
  private void prepareHistoryRecovery(XtreamClient previous,XtreamClient verified){
    if(previous==null||verified==null)return;
    List<String> sources=AppConfig.savedServers(this);if(previous.server()!=null&&!sources.contains(previous.server()))sources.add(previous.server());
    historyRecovery=LocalHistoryRecovery.verified(previous.username(),previous.password(),verified.username(),verified.password(),verified.server(),sources);
    historyRecoveryClient=verified;historyRecoveryAttempted=false;
  }
  private void recoverLocalHistory(){
    if(historyRecovery==null||historyRestoring||client==null)return;
    final XtreamClient session=client;final LocalHistoryRecovery recovery=historyRecovery;final int generation=profileGeneration;
    historyRestoring=true;historyRecoveryAttempted=true;
    new Thread(()->{int restored=0;boolean complete=true;try{
      restored=recovery.recover(playbackHistory,new LocalHistoryRecovery.Source(){
        public List<Catalog.Item> movies()throws Exception{return session.loadAll(CatalogSearch.Scope.MOVIES);}
        public List<Catalog.Item> series()throws Exception{return session.loadAll(CatalogSearch.Scope.SERIES);}
        public List<Catalog.Item> episodes(Catalog.Item parent)throws Exception{return session.episodes(parent);}
      });
    }catch(Exception unavailable){complete=false;}
    final int count=restored;final boolean success=complete;
    runOnUiThread(()->{if(client!=session||historyRecovery!=recovery||generation!=profileGeneration||isFinishing()||isDestroyed())return;
      historyRestoring=false;
      Toast.makeText(this,!success?"No se pudo completar la recuperación. El historial original se conserva; puedes reintentar.":count>0?"Progreso recuperado: "+count+" títulos":"No se encontraron más títulos coincidentes. El historial original se conserva.",Toast.LENGTH_LONG).show();
      if(!playing&&section.equals("Continuar viendo"))render();
    });}).start();
  }
  private void continueWatching(boolean preview){
    hydrateProfiles();
    if(!preview&&historyRecovery!=null&&!historyRecoveryAttempted&&playbackHistory.recent(playbackAccount()).isEmpty()&&historyRecovery.available(playbackHistory))recoverLocalHistory();
    if(preview||!television())title("Continuar viendo");
    if(!preview){
      if(historyRecovery!=null){TextView recover=action(historyRestoring?"Recuperando progreso…":"Recuperar historial guardado",this::recoverLocalHistory);recover.setEnabled(!historyRestoring);body.addView(recover);gap(body,10);}
      if(nativeProfile!=null){body.addView(action(refreshing?"Actualizando…":"Actualizar progreso",()->updateProfile(false,false)));gap(body,10);}
      List<PlaybackHistory.Entry> all=playbackHistory.recent(playbackAccount());int movies=0;for(PlaybackHistory.Entry entry:all)if(entry.item.id.startsWith("movie"))movies++;
      LinearLayout filters=new LinearLayout(this);body.addView(filters);String[] names={"Todo · "+all.size(),"Películas · "+movies,"Series · "+(all.size()-movies)};PlaybackHistory.Kind[] kinds=PlaybackHistory.Kind.values();
      for(int index=0;index<kinds.length;index++){
        PlaybackHistory.Kind kind=kinds[index];boolean active=kind==continueKind;TextView tab=action(names[index],()->{continueKind=kind;continueFocusId="";render();});tab.setTextSize(13);
        tab.setTextColor(active?NAVY:WHITE);tab.setBackground(active?gradient(CYAN,0xff12a9c6,12):shape(PANEL,12));
        tab.setOnFocusChangeListener((v,focus)->{tab.setTextColor(active||focus?NAVY:WHITE);tab.setBackground(active||focus?gradient(CYAN,0xff12a9c6,12):shape(PANEL,12));});
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,d(44),1);p.setMargins(0,0,d(4),0);filters.addView(tab,p);
      }gap(body,10);
    }
    displayedRecent=nativeProfile==null?new ArrayList<>():nativeProfile.resolveRecent(seen.values());
    boolean hasRecent=false;
    for(Catalog.Item recent:displayedRecent){
      boolean movie=recent.id.startsWith("movie"),chapter=recent.id.startsWith("episode");
      if(!preview&&continueKind!=PlaybackHistory.Kind.ALL&&!(movie&&continueKind==PlaybackHistory.Kind.MOVIES||chapter&&continueKind==PlaybackHistory.Kind.SERIES))continue;
      hasRecent=true;
      String label=movie?"Última película":chapter?"Último capítulo · "+recent.seriesTitle:"Último canal";
      body.addView(action(label+" · "+recent.title,()->openItem(recent)),new LinearLayout.LayoutParams(-1,d(48)));
      gap(body,10);
    }
    List<PlaybackHistory.Entry> entries=playbackHistory.recent(playbackAccount(),preview?PlaybackHistory.Kind.ALL:continueKind);
    if(!preview){String capacity=continueKind==PlaybackHistory.Kind.ALL?entries.size()+" de 16 títulos":entries.size()+" de 8 "+(continueKind==PlaybackHistory.Kind.MOVIES?"películas":"series");body.addView(text(capacity,12,MUTED,false));gap(body,8);}
    if(entries.isEmpty()&&!hasRecent)body.addView(text(nativeProfile==null?"Aquí aparecerán los títulos que dejes pendientes en este dispositivo.":"Aquí aparecerán los títulos que dejes pendientes con esta cuenta.",14,MUTED,false));
    appendContinueEntries(preview?entries.subList(0,Math.min(4,entries.size())):entries,!preview&&television());
    if(preview){body.addView(action("Ver todo · Continuar viendo",()->{continueKind=PlaybackHistory.Kind.ALL;section="Continuar viendo";render();}),new LinearLayout.LayoutParams(-1,d(44)));}
    else{gap(body,8);String note=continueKind==PlaybackHistory.Kind.ALL?"Máximo 8 películas y 8 series. Sale el título menos reciente del mismo tipo.":continueKind==PlaybackHistory.Kind.MOVIES?"Al agregar la 9.ª película, sale la menos reciente.":"Al agregar la 9.ª serie, sale la menos reciente.";body.addView(text(note,12,MUTED,false));}
  }
  private void continueSectionPreview(){
    if(!section.equals("Películas")&&!section.equals("Series"))return;
    playbackHistory.rememberBookmarks(playbackAccount(),items);
    PlaybackHistory.Kind kind=section.equals("Películas")?PlaybackHistory.Kind.MOVIES:PlaybackHistory.Kind.SERIES;
    List<PlaybackHistory.Entry> entries=playbackHistory.recent(playbackAccount(),kind);
    title("Continuar "+section.toLowerCase(Locale.ROOT));
    if(entries.isEmpty())body.addView(text("Los títulos que dejes pendientes aparecerán aquí.",14,MUTED,false));
    appendContinueEntries(entries.subList(0,Math.min(2,entries.size())),false);
    body.addView(action("Ver todo · Continuar "+section.toLowerCase(Locale.ROOT),()->{continueKind=kind;section="Continuar viendo";render();}),new LinearLayout.LayoutParams(-1,d(44)));gap(body,18);
  }
  private void appendContinueEntries(List<PlaybackHistory.Entry> entries,boolean tv){
    if(entries.isEmpty())return;
    ContinueWatchingView view=new ContinueWatchingView(this,entries,tv,continueFocusId,this::resumeEntry,this::removeContinueEntry,this::bindContinueCover);
    body.addView(view,new LinearLayout.LayoutParams(-1,-2));
    if(tv)initialFocus=view.initialFocus();
  }
  private void bindContinueCover(ImageView image,PlaybackHistory.Entry entry){
    Catalog.Item known=seen.get(entry.item.id);if((known==null||known.artwork.isEmpty())&&!entry.item.seriesId.isEmpty())known=seen.get(entry.item.seriesId);
    Artwork.intoHistory(image,PlaybackHistory.artworkKey(playbackAccount(),entry.item),known==null?entry.item.artwork:known.artwork);
  }
  private void removeContinueEntry(PlaybackHistory.Entry entry){
    List<PlaybackHistory.Entry> before=playbackHistory.recent(playbackAccount(),continueKind);int index=0;
    for(int i=0;i<before.size();i++)if(before.get(i).item.id.equals(entry.item.id)){index=i;break;}
    int scroll=body.getParent() instanceof ScrollView?((ScrollView)body.getParent()).getScrollY():0;
    playbackHistory.removeFromContinue(playbackAccount(),entry);
    List<PlaybackHistory.Entry> after=playbackHistory.recent(playbackAccount(),continueKind);
    continueFocusId=after.isEmpty()?"":after.get(Math.min(index,after.size()-1)).item.id;
    Toast.makeText(this,"Quitado de Continuar viendo. Conserva tu progreso.",Toast.LENGTH_SHORT).show();render();
    if(!television()&&body.getParent() instanceof ScrollView){ScrollView target=(ScrollView)body.getParent();target.post(()->target.scrollTo(0,scroll));}
  }
  private void resumeEntry(PlaybackHistory.Entry entry){
    if(client==null){Toast.makeText(this,"Conecta tu línea para continuar",Toast.LENGTH_LONG).show();return;}
    withFreshProgress(()->{
      try{
        Catalog.Item item=client.resume(entry);applyProgress(item);
        if(!item.seriesId.isEmpty()){
          PlaybackHistory.Entry latest=playbackHistory.lastSeries(playbackAccount(),item.seriesId);
          org.json.JSONObject cloud=nativeProfile==null?null:nativeProfile.record("progress",item.profile);
          Catalog.Item parent=seen.get(item.seriesId);
          if(parent==null)parent=new Catalog.Item(item.seriesId,item.seriesTitle,"Series","","",item.artwork);
          if(cloud!=null&&!cloud.optString("episodeId").isEmpty()&&(latest==null||cloud.optLong("updatedAt")>latest.updated)){
            openSeries(parent,true);return;
          }
          if(latest!=null){
            if(latest.completed){openSeries(parent,false);return;}
            item=client.resume(latest);
          }
        }
        play(item);
      }catch(Exception error){Toast.makeText(this,"No se pudo recuperar este título",Toast.LENGTH_LONG).show();}
    });
  }
  private void explore(){
    title("Explorar");body.addView(text("TV en vivo, películas y series",14,MUTED,false));gap(body,14);
    TextView find=action("⌕  Buscar en la categoría cargada",()->{section="Buscar";render();});body.addView(find,new LinearLayout.LayoutParams(-1,d(48)));gap(body,18);
    String[] names={"TV en vivo","Películas","Series","PPV HOY"};String[] icons={"◉","▶","▤","★"};int[] colors={0xff0d6887,0xff71532c,0xff603e85,0xff155a59};cards(names,icons,colors);
    if(!recentlyPlayed.isEmpty()){gap(body,20);title("Visto recientemente");catalogRow(recentlyPlayed.subList(0,Math.min(8,recentlyPlayed.size())));}
    if(!items.isEmpty()){gap(body,20);title("Explorar contenido");catalogRow(items.subList(0,Math.min(20,items.size())));}
  }
  private void favoritesPage(){
    hydrateProfiles();title("Mi lista");if(nativeProfile!=null){body.addView(action(refreshing?"Actualizando…":"Actualizar Mi lista",()->updateProfile(false,true)));gap(body,10);}List<Catalog.Item> matches=new ArrayList<>();
    for(Catalog.Item item:seen.values())if(!item.id.startsWith("episode")&&favorites.contains(favoriteId(item)))matches.add(item);
    if(client==null)for(Catalog.Item item:items)if(favorites.contains(favoriteId(item))&&!matches.contains(item))matches.add(item);
    if(matches.isEmpty()){body.addView(text("Mantén pulsada una portada para añadirla a Mi lista. Los favoritos sincronizados se cargan al abrir esta pantalla.",15,MUTED,false));return;}
    catalogRow(matches);
  }
  private void cards(String[] names,String[] icons,int[] colors){
    if(wide){LinearLayout row=new LinearLayout(this);body.addView(row);for(int i=0;i<names.length;i++){final String name=names[i],icon=icons[i];final int color=colors[i];
      TextView tile=categoryTile(icon,name,color);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,d(165),1);lp.rightMargin=d(9);row.addView(tile,lp);}}
    else{for(int start=0;start<names.length;start+=2){LinearLayout row=new LinearLayout(this);body.addView(row);
      for(int i=start;i<Math.min(names.length,start+2);i++){TextView tile=categoryTile(icons[i],names[i],colors[i]);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,d(138),1);lp.setMargins(d(3),d(3),d(3),d(4));row.addView(tile,lp);}}}
  }
  private TextView categoryTile(String icon,String name,int color){
    TextView tile=action(icon+"\n"+name.toUpperCase(Locale.ROOT),()->{section=name;render();});tile.setGravity(Gravity.CENTER);tile.setTextSize(wide?19:17);
    tile.setBackground(gradient(color,PANEL,16));tile.setOnFocusChangeListener((v,f)->{tile.setBackground(f?gradient(CYAN,color,16):gradient(color,PANEL,16));tile.setTextColor(f?NAVY:WHITE);});return tile;
  }
  private void sports(){if(client!=null&&!section.equals(loadedSection)){categoryPicker();return;}hero("PPV HOY en "+BoxPanel.name(),"Encuentra eventos disponibles en tu línea",()->{section="TV en vivo";render();});gap(body,20);title(client==null?"Vista previa de eventos":"Eventos PPV");List<Catalog.Item> sports=new ArrayList<>();for(Catalog.Item i:items)if(i.category.equals("PPV HOY")||client==null&&i.category.equals("Deportes"))sports.add(i);catalogGrid(sports);}
  private void guide(){title("Guía de programación");if(client==null){body.addView(text("Vista previa · Los horarios reales aparecerán si tu fuente incluye EPG.",15,MUTED,false));gap(body,20);guideTable();return;}body.addView(text("Selecciona un canal para consultar su EPG disponible.",15,MUTED,false));gap(body,14);int count=0;for(Catalog.Item i:items){if(!i.id.startsWith("live"))continue;TextView b=action("▣  "+i.title,()->loadEpg(i));body.addView(b,new LinearLayout.LayoutParams(-1,d(48)));gap(body,6);if(++count>=25)break;}if(count==0)body.addView(text("No hay canales para consultar.",15,MUTED,false));}
  private void loadEpg(Catalog.Item channel){final XtreamClient session=client;final int generation=profileGeneration;if(session==null)return;new Thread(()->{try{String value=session.epg(channel);runOnUiThread(()->{if(client!=session||generation!=profileGeneration||isFinishing()||isDestroyed())return;new AlertDialog.Builder(this).setTitle(channel.title).setMessage(value).setPositiveButton("Cerrar",null).show();});}catch(Exception e){runOnUiThread(()->{if(client==session&&generation==profileGeneration&&!isFinishing()&&!isDestroyed())Toast.makeText(this,"Guía no disponible",Toast.LENGTH_LONG).show();});}}).start();}
  private void guideTable(){body.addView(text("GUÍA DE PROGRAMACIÓN  ·  DEMO",17,CYAN,true));gap(body,9);for(int i=1;i<=3;i++){LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);line.setPadding(d(8),d(4),d(8),d(4));line.setBackground(shape(PANEL,8));TextView channel=text("Canal "+(char)('A'+i-1),14,WHITE,true);line.addView(channel,new LinearLayout.LayoutParams(d(wide?130:90),d(44)));TextView program=text("Programación no disponible",13,MUTED,false);line.addView(program);body.addView(line);gap(body,6);}}
  private void categoryPicker(){
    title(section);body.addView(text("Cargando categorías del servidor…",15,MUTED,false));
    final String requested=section;
    final LinearLayout target=body;
    new Thread(()->{try{
      List<XtreamClient.Group> groups=client.categories(requested);
      runOnUiThread(()->{
        if(!section.equals(requested)||body!=target)return;
        body.removeAllViews();continueSectionPreview();title(requested);
        List<XtreamClient.Group> visible=new ArrayList<>();
        for(XtreamClient.Group group:groups){
          if(requested.equals("PPV HOY")&&!group.name.toLowerCase(Locale.ROOT).matches(".*(ppv|evento|event|pay.per.view|ufc|boxeo).*"))continue;
          visible.add(group);
        }
        if(visible.isEmpty())body.addView(text("No hay categorías disponibles.",16,MUTED,false));
        else categoryGrid(visible,requested);
      });
    }catch(Exception e){runOnUiThread(()->{
      if(section.equals(requested)&&body==target){body.removeAllViews();continueSectionPreview();title(requested);body.addView(text("No se pudieron cargar categorías: "+e.getMessage(),15,MUTED,false));}
    });}}).start();
  }
  private void categoryGrid(List<XtreamClient.Group> groups,String requested){
    int columns=CatalogGridLayout.columns(television(),catalogWindowWidth());
    for(int start=0;start<groups.size();start+=columns){
      LinearLayout row=new LinearLayout(this);body.addView(row);
      for(int column=0;column<columns;column++){
        int index=start+column;
        if(index<groups.size()){
          XtreamClient.Group group=groups.get(index);
          TextView button=action("▣\n"+group.name,()->loadGroup(requested,group));
          button.setTextSize(wide?13:14);
          button.setMaxLines(3);
          button.setEllipsize(TextUtils.TruncateAt.END);
          LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,d(wide?84:80),1);
          lp.setMargins(d(3),d(3),d(3),d(6));row.addView(button,lp);
        }else row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
      }
    }
  }
  private void loadGroup(String requested,XtreamClient.Group group){
    final XtreamClient session=client;final int generation=profileGeneration;if(session==null)return;
    body.removeAllViews();title(group.name);body.addView(text("Cargando contenido…",15,MUTED,false));
    new Thread(()->{try{List<Catalog.Item> loaded=session.loadCategory(requested,group.id,group.name);runOnUiThread(()->{
      if(generation!=profileGeneration||client!=session||!section.equals(requested)||isFinishing()||isDestroyed())return;
      items=loaded;for(Catalog.Item item:loaded){seen.put(item.id,item);applyProfile(item);}accountFavorites.save(favoriteAccount,favorites);loadedSection=requested;activeGroup=group;activeGroupSection=requested;render();
    });}catch(Exception e){runOnUiThread(()->{if(generation!=profileGeneration||client!=session||isFinishing()||isDestroyed())return;new AlertDialog.Builder(this).setTitle("No se pudo cargar la categoría").setMessage("Revisa tu conexión y vuelve a intentarlo.").setPositiveButton("Aceptar",null).show();});}}).start();
  }
  private void catalog(){title(section);if(client!=null&&!section.equals("Mi lista")){TextView choose=action("Cambiar categoría",()->{loadedSection="";render();});body.addView(choose,new LinearLayout.LayoutParams(d(190),d(44)));gap(body,12);}List<Catalog.Item> matches=new ArrayList<>();for(Catalog.Item i:items)if(i.category.equals(section)||section.equals("TV en vivo")&&(i.category.equals("Deportes")||i.category.equals("PPV HOY"))||section.equals("Mi lista")&&favorites.contains(i.id))matches.add(i);if(matches.isEmpty()){body.addView(text("Aún no hay títulos en esta sección.",16,MUTED,false));return;}body.addView(text(client==null?"Contenido de demostración · selecciona una tarjeta":"Contenido de tu línea · selecciona una tarjeta",14,MUTED,false));gap(body,12);if(section.equals("TV en vivo")||section.equals("PPV HOY"))catalogGrid(matches);else catalogRow(matches);}
  private String browseKey(){return section+"|"+(activeGroup==null?"":activeGroup.id)+"|"+favoriteAccount;}
  private void rememberBrowse(Catalog.Item item){
    if(!section.equals("TV en vivo")||browseGrid==null||body==null)return;
    browseKey=browseKey();browseShown=browseGrid.shownCount();browseFocus=item==null?browseFocus:item.id;
    if(body.getParent() instanceof ScrollView)browseScroll=((ScrollView)body.getParent()).getScrollY();
  }
  private void catalogGrid(List<Catalog.Item> list){
    CatalogCardGrid grid=new CatalogCardGrid(this,list,television(),catalogWindowWidth(),item->poster(item,PANEL,item.id.startsWith("live")));
    if(section.equals("TV en vivo")){
      browseGrid=grid;
      if(browseKey.equals(browseKey())){
        grid.restoreShown(browseShown,browseFocus);
        if(body.getParent() instanceof ScrollView){ScrollView scroll=(ScrollView)body.getParent();int y=browseScroll;scroll.post(()->{if(browseGrid==grid&&!playing){if(television())grid.focusItem(browseFocus);scroll.scrollTo(0,y);}});}
      }
    }
    body.addView(grid,new LinearLayout.LayoutParams(-1,-2));
  }
  private void catalogRow(List<Catalog.Item> list){catalogGrid(list);}
  private FrameLayout poster(Catalog.Item item,int shade,boolean live){
      if(live){ChannelCard channel=new ChannelCard(this,item,favorites.contains(favoriteId(item)),()->openItem(item),()->{toggleFavorite(item);if(section.equals("Mi lista"))render();},()->detail(item));channel.prepareOnFocus(()->liveTransport.prepare(item.url));return channel;}
      FrameLayout card=new FrameLayout(this);card.setBackground(gradient(shade,PANEL,12));card.setClipToOutline(true);
      ImageView art=new ImageView(this);art.setScaleType(ImageView.ScaleType.CENTER_CROP);card.addView(art,new FrameLayout.LayoutParams(-1,-1));Artwork.into(art,item.artwork);
      LinearLayout caption=col();caption.setPadding(d(9),d(6),d(8),d(8));caption.setBackground(gradient(0x66071729,0xee071729,9));
      FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);card.addView(caption,cp);
      TextView type=text(live?"●  EN VIVO":item.category.toUpperCase(Locale.ROOT),10,CYAN,true);caption.addView(type);
      if(item.id.startsWith("movie")){long position=playbackHistory.position(playbackAccount(),item.id);if(position>0){TextView resume=text("Continuar · "+PlaybackHistory.time(position),11,CYAN,true);resume.setSingleLine(true);resume.setEllipsize(TextUtils.TruncateAt.END);caption.addView(resume);}}
      TextView name=text(item.title,14,WHITE,true);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);caption.addView(name);
      TextView save=action(favorites.contains(favoriteId(item))?"♥":"♡",()->{toggleFavorite(item);render();});save.setTextSize(20);
      FrameLayout.LayoutParams saveParams=new FrameLayout.LayoutParams(d(42),d(40),Gravity.TOP|Gravity.RIGHT);saveParams.setMargins(0,d(5),d(5),0);card.addView(save,saveParams);
      card.setFocusable(true);card.setOnClickListener(v->openItem(item));card.setOnLongClickListener(v->{detail(item);return true;});
      card.setOnFocusChangeListener((v,focus)->{card.setBackground(focus?gradient(CYAN,shade,12):gradient(shade,PANEL,12));card.setScaleX(focus?1.04f:1f);card.setScaleY(focus?1.04f:1f);});
      return card;
  }
  private int nIndex(Catalog.Item item){return Math.max(0,items.indexOf(item));}
  private void openItem(Catalog.Item item){
    if(item.id.startsWith("live")){play(item);return;}
    withFreshProgress(()->{
      applyProgress(item);
      if(MovieResumeDialog.show(this,playbackHistory,playbackAccount(),item,()->play(item)))return;
      if(client!=null&&item.id.startsWith("series"))openSeries(item,false);
      else play(item);
    });
  }
  private void openSeries(Catalog.Item item,boolean resumeLatest){
    final XtreamClient session=client;final LinearLayout origin=body;
    int request=++profileOpenGeneration;openingProfileTitle=true;
    new Thread(()->{try{
      List<Catalog.Item> episodes=session.episodes(item);
      runOnUiThread(()->{
        if(request!=profileOpenGeneration||client!=session||body!=origin||playing||isFinishing()||isDestroyed())return;
        cancelProfileOpen();
        if(episodes.isEmpty()){Toast.makeText(this,"Sin episodios disponibles",Toast.LENGTH_LONG).show();return;}
        episodeQueue=new ArrayList<>(episodes);episodeQueueSeries=item.id;episodeQueueClient=session;
        if(historyRecovery!=null)historyRecovery.restoreLoadedLegacy(playbackHistory,episodes);
        playbackHistory.rememberBookmarks(playbackAccount(),episodes);
        for(Catalog.Item episode:episodes)if(applyProgress(episode))seen.put(episode.id,episode);
        int recommended=EpisodeSelection.recommended(episodes,playbackHistory,playbackAccount());
        Catalog.Item next=episodes.get(recommended);
        if(resumeLatest&&playbackHistory.position(playbackAccount(),next.id)>0){
          org.json.JSONObject cloud=nativeProfile==null?null:nativeProfile.record("progress",next.profile);
          if(cloud==null||playbackHistory.updated(playbackAccount(),next.id)>=cloud.optLong("updatedAt")){play(next);return;}
        }
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(item.title)
            .setSingleChoiceItems(EpisodeSelection.labels(episodes,playbackHistory,playbackAccount()),recommended,(picker,index)->{picker.dismiss();play(episodes.get(index));})
            .setNeutralButton(playbackHistory.position(playbackAccount(),next.id)>0?"Continuar":"Ver capítulo",(picker,which)->play(next))
            .setNegativeButton("Cerrar",null).create();
        dialog.setOnShowListener(visible->{dialog.getListView().requestFocus();dialog.getListView().setSelection(recommended);});dialog.show();
      });
    }catch(Exception error){runOnUiThread(()->{if(request==profileOpenGeneration&&client==session&&body==origin&&!isFinishing()&&!isDestroyed()){cancelProfileOpen();Toast.makeText(this,"No se pudieron cargar episodios",Toast.LENGTH_LONG).show();}});}}).start();
  }
  private void detail(Catalog.Item i){new AlertDialog.Builder(this).setTitle(i.title).setMessage(i.description+(client==null?"\n\nContenido de demostración.":"\n\nContenido de tu línea.")).setPositiveButton("Reproducir",(a,b)->openItem(i)).setNeutralButton(favorites.contains(i.id)?"Quitar favorito":"Añadir favorito",(a,b)->{toggleFavorite(i);render();}).setNegativeButton("Cerrar",null).show();}
  private void openSearch(){
    if(!section.equals("Buscar")){searchOrigin=section;searchScope=CatalogSearch.Scope.forSection(section,searchScope);query="";}
    section="Buscar";render();
  }
  private void search(){
    title("Buscar en todas las carpetas");
    LinearLayout scopes=new LinearLayout(this);body.addView(scopes);
    for(CatalogSearch.Scope scope:CatalogSearch.Scope.values()){
      TextView tab=action(scope==CatalogSearch.Scope.CHANNELS?"Canales":scope.section,()->{searchScope=scope;render();});
      if(scope==searchScope){tab.setTextColor(NAVY);tab.setBackground(gradient(CYAN,0xff12a9c6,12));}
      scopes.addView(tab,new LinearLayout.LayoutParams(0,d(46),1));
    }
    gap(body,10);
    SearchInput input=new SearchInput(this);searchInput=input;input.setHint("Buscar "+(searchScope==CatalogSearch.Scope.CHANNELS?"canales":searchScope.section.toLowerCase(Locale.ROOT))+" en todas las carpetas");
    input.setTextColor(WHITE);input.setHintTextColor(MUTED);input.setText(query);body.addView(input);
    LinearLayout buttons=new LinearLayout(this);body.addView(buttons);
    TextView status=text("",14,MUTED,false);body.addView(status);gap(body,12);
    LinearLayout results=col();body.addView(results);
    final int page=searchScreenGeneration;
    Runnable submit=()->submitSearch(input.getText().toString(),status,results,page);
    TextView searchButton=action("Buscar",submit);buttons.addView(searchButton,new LinearLayout.LayoutParams(0,d(44),1));input.bind(searchButton,submit);
    buttons.addView(action("Volver",()->{section=searchOrigin;render();}),new LinearLayout.LayoutParams(0,d(44),1));
    input.addTextChangedListener(new android.text.TextWatcher(){
      public void beforeTextChanged(CharSequence t,int start,int count,int after){}
      public void onTextChanged(CharSequence t,int start,int before,int count){
        query=t.toString();searchGeneration++;
        if(searchDebounce!=null)controlHandler.removeCallbacks(searchDebounce);
        searchDebounce=submit;controlHandler.postDelayed(searchDebounce,300);
      }
      public void afterTextChanged(android.text.Editable text){}
    });
    submit.run();
    if(wide)input.requestFocus();
  }
  private void submitSearch(String text,TextView status,LinearLayout results,int page){
    if(page!=searchScreenGeneration||isFinishing()||isDestroyed()||!section.equals("Buscar")||results.getParent()==null)return;
    if(searchDebounce!=null){controlHandler.removeCallbacks(searchDebounce);searchDebounce=null;}
    query=text.trim();int request=++searchGeneration;
    results.removeAllViews();
    if(query.isEmpty()){status.setText("Escribe el nombre del contenido. Se buscará dentro de todas las carpetas de esta sección.");return;}
    final XtreamClient session=client;final CatalogSearch.Scope scope=searchScope;final String searched=query;
    if(searchIndex==null||searchClient!=session){
      searchClient=session;
      searchIndex=new CatalogSearch(type->session==null?Catalog.demo():session.loadAll(type));
    }
    final CatalogSearch index=searchIndex;
    status.setText("Buscando en todas las carpetas de "+(scope==CatalogSearch.Scope.CHANNELS?"Canales":scope.section)+"…");
    searchExecutor.execute(()->{
      if(request!=searchGeneration)return;
      try{
        List<Catalog.Item> all=index.all(scope);
        List<Catalog.Item> matches=CatalogSearch.filter(all,scope,searched);
        runOnUiThread(()->{
          if(request!=searchGeneration||client!=session||!section.equals("Buscar")||isFinishing()||isDestroyed())return;
          status.setText(matches.isEmpty()?"Sin resultados en todas las carpetas de esta sección.":matches.size()+" resultados · todas las carpetas de "+(scope==CatalogSearch.Scope.CHANNELS?"Canales":scope.section));
          showSearchResults(results,matches,all,scope,status);
        });
      }catch(Exception error){runOnUiThread(()->{
        if(request!=searchGeneration||!section.equals("Buscar")||client!=session||isFinishing()||isDestroyed())return;
        status.setText("No se pudo cargar la búsqueda completa. Pulsa Buscar para reintentar.");
      });}
    });
  }
  private void showSearchResults(LinearLayout results,List<Catalog.Item> matches,List<Catalog.Item> all,CatalogSearch.Scope scope,TextView status){
    playbackHistory.rememberBookmarks(playbackAccount(),matches);
    results.removeAllViews();
    CatalogCardGrid grid=new CatalogCardGrid(this,matches,television(),catalogWindowWidth(),item->{
      seen.put(item.id,item);applyProfile(item);
      LinearLayout cell=col();
      FrameLayout card=poster(item,PANEL,scope==CatalogSearch.Scope.CHANNELS);cell.addView(card,new LinearLayout.LayoutParams(-1,0,1));
      card.setOnClickListener(v->{
        if(scope==CatalogSearch.Scope.CHANNELS){items=new ArrayList<>();for(Catalog.Item candidate:all)if(candidate.description.equals(item.description))items.add(candidate);loadedSection="TV en vivo";activeGroup=null;activeGroupSection="";}
        openItem(item);
      });
      TextView folder=text(item.description,11,MUTED,false);folder.setMaxLines(1);folder.setEllipsize(TextUtils.TruncateAt.END);cell.addView(folder);
      return cell;
    });
    results.addView(grid,new LinearLayout.LayoutParams(-1,-2));
  }
  private String formatExpiry(String value){try{long unix=Long.parseLong(value);if(unix<=0)return "Sin fecha";return new java.text.SimpleDateFormat("dd/MM/yyyy",Locale.getDefault()).format(new java.util.Date(unix*1000));}catch(Exception e){return "No disponible";}}
  private void showCrashDiagnostics(String report,boolean pending){
    if(isFinishing()||isDestroyed())return;
    new AlertDialog.Builder(this).setTitle("Diagnóstico de cierres").setMessage(report)
      .setPositiveButton("Copiar",(dialog,which)->{
        ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        if(clipboard!=null){clipboard.setPrimaryClip(ClipData.newPlainText("Diagnóstico de cierres",report));Toast.makeText(this,"Diagnóstico copiado",Toast.LENGTH_SHORT).show();}
        if(pending)CrashDiagnostics.acknowledge(this,report);
      }).setNegativeButton("Cerrar",(dialog,which)->{if(pending)CrashDiagnostics.acknowledge(this,report);}).show();
  }
  private void account(){
    title("Cuenta y configuración");
    boolean columns=catalogWindowWidth()>=640;
    LinearLayout content=new LinearLayout(this);content.setOrientation(columns?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
    body.addView(content,new LinearLayout.LayoutParams(-1,-2));
    LinearLayout account=col();
    content.addView(account,columns?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-1,-2));
    account.addView(action("Diagnóstico de cierres",()->showCrashDiagnostics(CrashDiagnostics.report(this),false)),new LinearLayout.LayoutParams(d(260),d(52)));gap(account,14);
    account.addView(text(client==null?"Sesión de demostración":"Línea activa",18,WHITE,true));gap(account,10);
    account.addView(text(client==null?"La fecha de vencimiento y el límite de dispositivos se mostrarán al conectar una línea.":"Vencimiento: "+formatExpiry(client.expires)+"  ·  Conexiones: "+client.maxConnections,15,MUTED,false));gap(account,20);
    if(client!=null){
      account.addView(text(ProfileReference.managed(client.server())?"Conexión HTTPS y sincronización con la web activas.":client.server()!=null&&client.server().startsWith("https://")?"Conexión HTTPS activa.":"El servidor utiliza HTTP sin cifrado.",13,MUTED,false));gap(account,20);
      if(!BoxPanel.enabled){account.addView(action("VPN",this::openVpn),new LinearLayout.LayoutParams(d(185),d(52)));gap(account,14);
      account.addView(text("VPN: "+(VpnTunnel.isConnected()?"conectada":"sin conexión"),14,MUTED,false));gap(account,10);
      account.addView(action("Desconectar VPN",this::disconnectVpn),new LinearLayout.LayoutParams(d(185),d(52)));gap(account,14);}
    }
    account.addView(action("Cerrar sesión",()->{closeProfile();SessionStore.clear(this);savedSessionAvailable=false;favorites.clear();logged=false;client=null;items=Catalog.demo();loadedSection="";activeGroup=null;activeGroupSection="";recentlyPlayed.clear();seen.clear();render();}),new LinearLayout.LayoutParams(d(185),d(52)));
    LinearLayout.LayoutParams updateParams=columns?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-1,-2);
    if(columns)updateParams.leftMargin=d(24);else updateParams.topMargin=d(28);
    content.addView(new AccountUpdatesView(this),updateParams);
  }
  private void devices(){title("Dispositivos compatibles");body.addView(text("Amazon Fire TV · Firestick · Android TV · TV Box · Celular Android",18,WHITE,false));gap(body,12);body.addView(text("Usa el control remoto en TV o toca las tarjetas en tu celular.",15,MUTED,false));}
  private Catalog.Item nextChannel(Catalog.Item current){
    int start=-1;for(int i=0;i<items.size();i++)if(items.get(i).id.equals(current.id)){start=i;break;}
    if(start<0)return null;
    for(int offset=1;offset<items.size();offset++){
      Catalog.Item candidate=items.get((start+offset)%items.size());
      if(candidate.id.startsWith("live")&&candidate.category.equals(current.category)
        &&candidate.description.equals(current.description)&&candidate.url!=null&&!candidate.url.isEmpty())return candidate;
    }
    return null;
  }
  private void findNextOnline(Catalog.Item from){
    awaitingLiveAutoAdvance=false;liveAutoAdvanceStatus=null;advanceVisited.clear();advanceVisited.add(from.id);
    int count=0;for(Catalog.Item candidate:items)if(candidate.id.startsWith("live")
      &&candidate.category.equals(from.category)&&candidate.description.equals(from.description)
      &&candidate.url!=null&&!candidate.url.isEmpty()&&!candidate.id.equals(from.id))count++;
    advanceLimit=count;advanceAttempts=0;findingOnline=count>0;
    if(findingOnline)tryNextOnline(from);else unavailableCurrent("No hay más canales disponibles en esta lista");
  }
  private void tryNextOnline(Catalog.Item from){
    if(!findingOnline||advanceAttempts>=advanceLimit){findingOnline=false;unavailableCurrent("No hay más canales disponibles en esta lista");return;}
    Catalog.Item candidate=nextChannel(from);
    // Never revisit a failed slot or loop forever through duplicate IDs.
    for(int skipped=0;candidate!=null&&advanceVisited.contains(candidate.id)&&skipped<items.size();skipped++)candidate=nextChannel(candidate);
    if(candidate!=null&&advanceVisited.contains(candidate.id))candidate=null;
    if(candidate==null){findingOnline=false;unavailableCurrent("No hay más canales disponibles en esta lista");return;}
    advanceVisited.add(candidate.id);advanceAttempts++;play(candidate);
  }
  private void acceptNextOnline(Catalog.Item item,ExoPlayer expected,FrameLayout stage){
    if(!findingOnline||!playing||currentItem!=item||video!=expected)return;
    findingOnline=false;advanceVisited.clear();
    if(advanceTimeout!=null){controlHandler.removeCallbacks(advanceTimeout);advanceTimeout=null;}
    View searching=stage.findViewWithTag("searching");if(searching!=null)stage.removeView(searching);
  }
  private void unavailableCurrent(String status){
    View view=getWindow().getDecorView().findViewWithTag("player_stage");
    if(view instanceof FrameLayout&&currentItem!=null){
      if(video!=null&&currentItem.id.startsWith("live")){
        awaitingLiveAutoAdvance=true;liveAutoAdvanceStatus=status;livePlayerFailed=true;
        if(liveRecovery!=null){liveRecovery.close();liveRecovery=null;}video.pause();
        if(advanceTimeout!=null){controlHandler.removeCallbacks(advanceTimeout);advanceTimeout=null;}
      }
      unavailable((FrameLayout)view,currentItem,status);
    }
  }
  private void unavailable(FrameLayout stage,Catalog.Item item,String status){
    if(stage.findViewWithTag("unavailable")!=null)return;
    if(playerControls!=null)playerControls.setVisibility(View.GONE);
    if(hideControls!=null)controlHandler.removeCallbacks(hideControls);
    boolean live=item.id.startsWith("live");Catalog.Item next=live&&status==null?nextChannel(item):null;
    FrameLayout cover=new FrameLayout(this);cover.setTag("unavailable");cover.setBackgroundColor(NAVY);
    stage.addView(cover,new FrameLayout.LayoutParams(-1,-1));
    ImageView artwork=new ImageView(this);artwork.setImageResource(R.drawable.entertainment_hero);
    artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);artwork.setAlpha(0.48f);
    cover.addView(artwork,new FrameLayout.LayoutParams(-1,-1));
    LinearLayout panel=col();panel.setGravity(Gravity.CENTER);panel.setPadding(d(24),d(16),d(24),d(16));
    panel.setBackgroundColor(0xcc071729);cover.addView(panel,new FrameLayout.LayoutParams(-1,-1));
    TextView brand=text(BoxPanel.name(),wide?26:24,CYAN,true);brand.setGravity(Gravity.CENTER);panel.addView(brand);
    gap(panel,18);
    TextView message=text(live?"Canal no disponible":"Contenido no disponible",wide?27:23,WHITE,true);
    message.setGravity(Gravity.CENTER);panel.addView(message);
    gap(panel,8);
    TextView suggestion=text(status!=null?status:next!=null?"Conectando al siguiente canal disponible":"Inténtalo más tarde",wide?19:17,WHITE,false);
    suggestion.setGravity(Gravity.CENTER);panel.addView(suggestion);
    gap(panel,23);
    if(!live){TextView retry=action("Reintentar",()->{if(playing&&currentItem==item)play(item);});panel.addView(retry,new LinearLayout.LayoutParams(d(220),d(48)));gap(panel,10);}
    if(next!=null){
      TextView counter=text("3",wide?42:38,CYAN,true);counter.setGravity(Gravity.CENTER);
      panel.addView(counter,new LinearLayout.LayoutParams(d(220),d(62)));gap(panel,10);
      final int[] remaining={3};
      countdownTick=new Runnable(){@Override public void run(){
        if(!playing||currentItem!=item||stage.findViewWithTag("unavailable")!=cover)return;
        remaining[0]--;
        if(remaining[0]>0){counter.setText(String.valueOf(remaining[0]));controlHandler.postDelayed(this,1000);}
        else{countdownTick=null;findNextOnline(item);}
      }};
      controlHandler.postDelayed(countdownTick,1000);
    }
    TextView back=action(live?"Volver a canales":"Volver",this::render);
    panel.addView(back,new LinearLayout.LayoutParams(d(220),d(48)));back.requestFocus();
  }
  private void showPlayerControls(){
    if(episodeEndView!=null||awaitingLiveRecoveryChoice||awaitingLiveAutoAdvance)return;
    if(vodSession!=null&&playerView!=null){playerView.showController();return;}
    if(playerControls==null)return;playerControls.setVisibility(View.VISIBLE);
    if(hideControls!=null)controlHandler.removeCallbacks(hideControls);
    hideControls=()->{if(playerControls!=null)playerControls.setVisibility(View.GONE);};controlHandler.postDelayed(hideControls,5000);
  }
  private String favoriteId(Catalog.Item item){return item.id.startsWith("episode")&&!item.seriesId.isEmpty()?item.seriesId:item.id;}
  private void toggleFavorite(Catalog.Item item){
    String id=favoriteId(item);if(!favorites.add(id))favorites.remove(id);
    accountFavorites.save(favoriteAccount,favorites);if(nativeProfile!=null)nativeProfile.favorite(item,favorites.contains(favoriteId(item)));
    Toast.makeText(this,favorites.contains(favoriteId(item))?"Añadido a Mi lista":"Quitado de Mi lista",Toast.LENGTH_SHORT).show();
  }
  private void play(Catalog.Item item){
    cancelProfileOpen();
    if(BoxPanel.enabled&&!BoxPanel.authorized()){showBoxBlocked();return;}
    if(item.url==null||item.url.isEmpty()){Toast.makeText(this,"Este título no tiene enlace de reproducción",Toast.LENGTH_LONG).show();return;}
    final boolean vod=!item.id.startsWith("live");
    final boolean sameSession=playing&&currentItem==item;
    if(!playing)rememberBrowse(item);
    final boolean restoreLiveAutoAdvance=sameSession&&!vod&&awaitingLiveAutoAdvance;
    final boolean restoreLiveChoice=sameSession&&!vod&&(awaitingLiveRecoveryChoice||restoreLiveAutoAdvance);
    final long lifecyclePosition=sameSession&&vod?resumePosition:-1;
    final boolean lifecyclePaused=sameSession&&resumePaused;
    final boolean restoreEpisodeEnd=sameSession&&resumeEpisodeEnded;
    if(!sameSession){liveAutoAdvanceStatus=null;liveRetries=new LivePlaybackRecovery.RetryState();liveMediaUrl=vod?null:liveTransport.preferred(item.url);}
    // Flush the OLD item's bookmark while its player and identity still belong together.
    boolean reuse=canReuseLivePlayer(item);
    releaseVideo(reuse);currentItem=item;seen.put(item.id,item);recentlyPlayed.remove(item);recentlyPlayed.add(0,item);playing=true;
    awaitingLiveRecoveryChoice=restoreLiveChoice&&!restoreLiveAutoAdvance;awaitingLiveAutoAdvance=restoreLiveAutoAdvance;
    wide=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    FrameLayout stage=new FrameLayout(this);stage.setTag("player_stage");stage.setBackgroundColor(Color.BLACK);setContentView(stage);
    playerView=new PlayerView(this);playerView.setUseController(false);playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);playerView.setKeepScreenOn(true);if(vod)VodPlayerControls.configure(playerView);stage.addView(playerView,new FrameLayout.LayoutParams(-1,-1));
    if(!reuse)video=createPlayer();if(nativeProfile!=null)PlayerTrackPreferences.apply(video,nativeProfile);playerView.setPlayer(video);
    final ExoPlayer activePlayer=video;
    if(nativeProfile!=null&&item.profile!=null&&!restoreLiveChoice)playbackMetrics=new NativePlaybackMetrics(video,nativeProfile,item.profile,playbackTransfer);
    final PlayerView activeView=playerView;
    if(sameSession && resumeTrackParameters!=null)video.setTrackSelectionParameters(resumeTrackParameters);
    resumeTrackParameters=null;
    playbackListener=new Player.Listener(){@Override public void onRenderedFirstFrame(){if(!vod&&currentItem==item&&video==activePlayer){liveTransport.rendered(item.url,liveMediaUrl);acceptNextOnline(item,activePlayer,stage);}}@Override public void onIsPlayingChanged(boolean isPlaying){if(isPlaying&&activePlayer.getPlaybackState()==Player.STATE_READY)acceptNextOnline(item,activePlayer,stage);}@Override public void onPlaybackStateChanged(int state){
      if(currentItem!=item||video!=activePlayer||!playing)return;
      if(state!=Player.STATE_READY)return;
      if(activePlayer.isPlaying())acceptNextOnline(item,activePlayer,stage);
    }@Override public void onPlayerError(PlaybackException error){
      if(!playing||currentItem!=item||video!=activePlayer)return;
      if(!vod)livePlayerFailed=true;
      if(findingOnline)controlHandler.post(()->{if(playing&&findingOnline&&currentItem==item&&video==activePlayer)tryNextOnline(item);});
      else if(vod&&(vodSession==null||!vodSession.recover(error)))unavailable(stage,item,null);
    }};video.addListener(playbackListener);
    if(!vod&&!restoreLiveChoice)attachLiveRecovery(item,activePlayer);
    if(vod){
      final String account=playbackAccount();final NativeProfileSync sync=nativeProfile;
      playbackHistory.remember(account,item);Artwork.rememberHistory(getApplicationContext(),PlaybackHistory.artworkKey(account,item),item.artwork);
      vodSession=new VodPlaybackSession(video,playbackHistory,account,item.id,()->{if(sync!=null&&sync==nativeProfile)sync.progress(item,playbackHistory,account);});
      vodSession.start(MediaItem.fromUri(item.url),lifecyclePosition,lifecyclePaused);
    }
    else{MediaItem liveItem=liveTransport.mediaItem(item.url,liveMediaUrl);
      if(reuse)video.setMediaSource(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(playbackDataFactory()).createMediaSource(liveItem));else video.setMediaItem(liveItem);
      video.setPlayWhenReady(!lifecyclePaused&&!restoreLiveChoice);if(!restoreLiveChoice)video.prepare();}
    resumePosition=-1;resumePaused=false;resumeEpisodeEnded=false;
    if(!vod){View tapLayer=new View(this);stage.addView(tapLayer,new FrameLayout.LayoutParams(-1,-1));tapLayer.setOnClickListener(v->{if(playerControls!=null&&playerControls.getVisibility()==View.VISIBLE)playerControls.setVisibility(View.GONE);else showPlayerControls();});}
    playerControls=new FrameLayout(this);stage.addView(playerControls,new FrameLayout.LayoutParams(-1,-1));
    if(vod)playerView.setControllerVisibilityListener((PlayerView.ControllerVisibilityListener)visibility->{if(playerView==activeView&&playerControls!=null)playerControls.setVisibility(visibility);});
    LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);top.setPadding(d(12),d(10),d(12),d(10));top.setBackground(gradient(0xe6071729,0x99071729,0));
    playerControls.addView(top,new FrameLayout.LayoutParams(-1,d(65),Gravity.TOP));
    TextView back=action("←",this::render);top.addView(back,new LinearLayout.LayoutParams(d(49),d(45)));
    TextView label=text(BoxPanel.name()+"  ·  "+item.title,wide?18:15,WHITE,true);label.setSingleLine(true);label.setEllipsize(android.text.TextUtils.TruncateAt.END);LinearLayout.LayoutParams labelParams=new LinearLayout.LayoutParams(0,-1,1);labelParams.leftMargin=d(10);top.addView(label,labelParams);
    TextView fav=action("♡",()->{toggleFavorite(item);showPlayerControls();});top.addView(fav,new LinearLayout.LayoutParams(d(48),d(45)));
    if(vod){
      HorizontalScrollView toolbar=new HorizontalScrollView(this);toolbar.setHorizontalScrollBarEnabled(false);
      FrameLayout.LayoutParams toolbarParams=new FrameLayout.LayoutParams(-1,d(48),Gravity.TOP);toolbarParams.topMargin=d(65);playerControls.addView(toolbar,toolbarParams);
      LinearLayout options=new LinearLayout(this);options.setPadding(d(12),0,d(12),0);options.setBackgroundColor(0xc0071729);toolbar.addView(options);
      if(EpisodeQueue.isEpisode(item)){
        nextEpisodeButton=action("Siguiente capítulo",()->{if(episodeController!=null)episodeController.nextNow();});
        nextEpisodeButton.setEnabled(false);options.addView(nextEpisodeButton,new LinearLayout.LayoutParams(d(160),d(45)));
        automaticEpisodeButton=action("",this::toggleEpisodeAutomatic);
        automaticEpisodeButton.setText(prefs.getBoolean("series_autoplay",true)?"Auto: activada":"Auto: desactivada");
        options.addView(automaticEpisodeButton,new LinearLayout.LayoutParams(d(150),d(45)));
      }
      options.addView(action("Audio",()->openTrackOptions(activePlayer,C.TRACK_TYPE_AUDIO)),new LinearLayout.LayoutParams(d(90),d(45)));
      options.addView(action("Subtítulos",()->openTrackOptions(activePlayer,C.TRACK_TYPE_TEXT)),new LinearLayout.LayoutParams(d(110),d(45)));
      TextView restart=action("Desde inicio",()->{if(video==activePlayer){playbackHistory.reset(playbackAccount(),item.id);video.seekTo(0);video.play();showPlayerControls();}});restart.setTextSize(12);options.addView(restart,new LinearLayout.LayoutParams(d(95),d(45)));
      options.addView(action("⛶",()->{if(playerView==activeView){int mode=playerView.getResizeMode();playerView.setResizeMode(mode==AspectRatioFrameLayout.RESIZE_MODE_FIT?AspectRatioFrameLayout.RESIZE_MODE_ZOOM:AspectRatioFrameLayout.RESIZE_MODE_FIT);showPlayerControls();}}),new LinearLayout.LayoutParams(d(48),d(45)));
    }else{
    LinearLayout bottom=new LinearLayout(this);bottom.setGravity(Gravity.CENTER);bottom.setPadding(d(8),d(8),d(8),d(8));bottom.setBackground(gradient(0x33071729,0xc6071729,0));
    playerControls.addView(bottom,new FrameLayout.LayoutParams(-1,d(76),Gravity.BOTTOM));
    TextView pause=action("❚❚",()->{});pause.setOnClickListener(v->{if(video==null)return;if(video.getPlayWhenReady()){video.pause();pauseLabel(pause,false);}else{video.play();pauseLabel(pause,true);}showPlayerControls();});bottom.addView(pause,new LinearLayout.LayoutParams(d(54),d(48)));
    TextView guideButton=action("Guía",()->{if(client!=null&&item.id.startsWith("live"))loadEpg(item);else Toast.makeText(this,"Guía no disponible para este título",Toast.LENGTH_SHORT).show();showPlayerControls();});bottom.addView(guideButton,new LinearLayout.LayoutParams(0,d(48),1));
    TextView channelList=action("Canales",()->{render();});bottom.addView(channelList,new LinearLayout.LayoutParams(0,d(48),1));
    TextView liveAudio=action("Audio",()->{if(video!=null)openLiveAudioOptions(video);});liveAudio.setTag("live_audio");bottom.addView(liveAudio,new LinearLayout.LayoutParams(0,d(48),1));
    TextView aspect=action("⛶",()->{if(playerView==null)return;int mode=playerView.getResizeMode();playerView.setResizeMode(mode==AspectRatioFrameLayout.RESIZE_MODE_FIT?AspectRatioFrameLayout.RESIZE_MODE_ZOOM:AspectRatioFrameLayout.RESIZE_MODE_FIT);showPlayerControls();});bottom.addView(aspect,new LinearLayout.LayoutParams(d(51),d(48)));
    }
    if(findingOnline){
      TextView searching=text("Buscando el siguiente canal disponible…",wide?20:17,WHITE,true);
      searching.setTag("searching");searching.setGravity(Gravity.CENTER);searching.setBackgroundColor(0xb0071729);
      stage.addView(searching,new FrameLayout.LayoutParams(-1,d(62),Gravity.CENTER));
      advanceTimeout=()->{if(playing&&findingOnline&&currentItem==item)tryNextOnline(item);};
      controlHandler.postDelayed(advanceTimeout,5000);
    }
    if(vod)playerView.requestFocus();else back.requestFocus();showPlayerControls();
    if(restoreLiveAutoAdvance)showLiveAutoAdvance(item,activePlayer);else if(restoreLiveChoice)showLiveRecoveryOptions(item,activePlayer);
    if(EpisodeQueue.isEpisode(item))setupEpisodePlayback(item,activePlayer,stage,restoreEpisodeEnd);
  }
  private boolean canReuseLivePlayer(Catalog.Item next){
    return playing&&!awaitingLiveRecoveryChoice&&!awaitingLiveAutoAdvance&&video!=null&&playbackTransfer!=null&&currentItem!=null
        &&currentItem.id.startsWith("live")&&next.id.startsWith("live")&&video.getPlayerError()==null&&!livePlayerFailed
        &&java.util.Objects.equals(playerAccount,playbackAccount())
        &&playerCompatibleAudio==(prefs==null||prefs.getBoolean(AudioRenderersFactory.COMPATIBLE_KEY,true));
  }
  // Capture this viewing's transfer at factory creation, including all future
  // HLS segment/retry sources. Even late initialization keeps the old identity.
  androidx.media3.datasource.DefaultDataSource.Factory playbackDataFactory(){
    androidx.media3.datasource.okhttp.OkHttpDataSource.Factory http=new androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(
        SharedNetwork.media(currentItem!=null&&ExclusiveCatalog.item(currentItem.id)?45000:20000));
    if(nativeProfile!=null&&client!=null&&ProfileReference.managed(client.server()))http.setUserAgent("SNAPTVNOW/"+UpdateChecker.installedName(this)+" (Android)").setDefaultRequestProperties(java.util.Collections.singletonMap(PlaybackTransfer.MONITOR_REQUEST_HEADER,playbackViewerId));
    androidx.media3.datasource.DefaultDataSource.Factory data=new androidx.media3.datasource.DefaultDataSource.Factory(this,http).setTransferListener(playbackTransfer);
    return data;
  }
  ExoPlayer createPlayer(){
    playbackTransfer=new PlaybackTransfer();livePlayerFailed=false;
    boolean compatible=currentItem!=null&&currentItem.id.startsWith("live")&&(prefs==null||prefs.getBoolean(AudioRenderersFactory.COMPATIBLE_KEY,true));
    playerCompatibleAudio=compatible;playerAccount=playbackAccount();
    boolean live=currentItem!=null&&currentItem.id.startsWith("live");
    androidx.media3.exoplayer.DefaultLoadControl buffer=PlaybackBufferPolicy.create(live);adaptiveLiveBuffer=buffer instanceof AdaptiveLiveBuffer?(AdaptiveLiveBuffer)buffer:null;
    return new ExoPlayer.Builder(this,new AudioRenderersFactory(this,compatible))
        .setLoadControl(buffer)
        .setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(playbackDataFactory()))
        .setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true)
        .setHandleAudioBecomingNoisy(true).setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000).build();
  }
  private void attachLiveRecovery(Catalog.Item item,ExoPlayer activePlayer){
    if(audioDiagnostics!=null)audioDiagnostics.close();audioDiagnostics=new LiveAudioDiagnostics(activePlayer);
    liveRecovery=new LivePlaybackRecovery(activePlayer,liveRetries,playbackTransfer,reason->{
      if(!playing||currentItem!=item||video!=activePlayer)return;
      livePlayerFailed=true;
      if(findingOnline){tryNextOnline(item);return;}
      android.util.Log.w("LiveRecovery",reason); // No stream URL, account or credentials in logs.
      if(liveRetries.recoveryRequests>=5&&showLiveAutoAdvance(item,activePlayer))return;
      liveTransport.failed(item.url,liveMediaUrl);
      if(!liveRetries.alternateTransportTried){String alternate=LiveTransportPolicy.alternative(liveMediaUrl);if(alternate!=null){liveRetries.alternateTransportTried=true;liveMediaUrl=alternate;}}
      rebuildLivePlayer(item,activePlayer);
    });
    final LivePlaybackRecovery recovery=liveRecovery;
    liveFrameListener=(presentationTimeUs,releaseTimeNs,format,mediaFormat)->recovery.videoFrame();activePlayer.setVideoFrameMetadataListener(liveFrameListener);
    liveTrackListener=new Player.Listener(){private boolean rendered,buffering;
      @Override public void onRenderedFirstFrame(){
        if(!rendered&&video==activePlayer&&currentItem==item&&nativeProfile!=null)nativeProfile.watchedLive(item);
        rendered=true;
      }
      @Override public void onPlaybackStateChanged(int state){
        if(video!=activePlayer||currentItem!=item||adaptiveLiveBuffer==null)return;
        long now=android.os.SystemClock.elapsedRealtime();
        if(state==Player.STATE_BUFFERING&&rendered&&!buffering&&activePlayer.getPlayWhenReady()&&activePlayer.getPlaybackSuppressionReason()==Player.PLAYBACK_SUPPRESSION_REASON_NONE)adaptiveLiveBuffer.stalled(now);
        if(state==Player.STATE_READY)adaptiveLiveBuffer.healthy(now);
        buffering=state==Player.STATE_BUFFERING;
      }
      @Override public void onTracksChanged(androidx.media3.common.Tracks tracks){
      recovery.videoExpected(tracks.isTypeSelected(C.TRACK_TYPE_VIDEO));
    }};activePlayer.addListener(liveTrackListener);
  }
  private void rebuildLivePlayer(Catalog.Item item,ExoPlayer expected){
    rebuildLivePlayer(item,expected,false);
  }
  private void rebuildLivePlayer(Catalog.Item item,ExoPlayer expected,boolean userAudioChange){
    if(!playing||awaitingLiveRecoveryChoice||awaitingLiveAutoAdvance||currentItem!=item||video!=expected||playerView==null||!expected.getPlayWhenReady()&&!userAudioChange)return;
    boolean resume=expected.getPlayWhenReady();
    TrackSelectionParameters tracks=expected.getTrackSelectionParameters();
    // Keep the existing surface, aspect ratio, controls and TV focus during recovery.
    playerView.setKeepContentOnPlayerReset(true);
    if(liveRecovery!=null){liveRecovery.close();liveRecovery=null;}
    if(playbackMetrics!=null){playbackMetrics.close();playbackMetrics=null;}
    if(audioDiagnostics!=null){audioDiagnostics.close();audioDiagnostics=null;}
    if(playbackListener!=null)expected.removeListener(playbackListener);if(liveTrackListener!=null)expected.removeListener(liveTrackListener);if(liveFrameListener!=null)expected.clearVideoFrameMetadataListener(liveFrameListener);playbackListener=liveTrackListener=null;liveFrameListener=null;
    releaseNativePlayback();video=null;playerView.setPlayer(null);expected.release();
    video=createPlayer();if(nativeProfile!=null)PlayerTrackPreferences.apply(video,nativeProfile);playerView.setPlayer(video);attachLiveRecovery(item,video);if(nativeProfile!=null&&item.profile!=null)playbackMetrics=new NativePlaybackMetrics(video,nativeProfile,item.profile,playbackTransfer);
    if(tracks!=null)video.setTrackSelectionParameters(tracks);
    ExoPlayer replacement=video;String played=liveMediaUrl;playbackListener=new Player.Listener(){@Override public void onRenderedFirstFrame(){if(currentItem==item&&video==replacement)liveTransport.rendered(item.url,played);}};replacement.addListener(playbackListener);
    video.setMediaItem(liveTransport.mediaItem(item.url,liveMediaUrl));video.setPlayWhenReady(resume);video.prepare();if(resume)video.play();
  }
  private boolean showLiveAutoAdvance(Catalog.Item item,ExoPlayer expected){
    if(!playing||currentItem!=item||video!=expected||isFinishing()||isDestroyed())return false;
    View found=getWindow().getDecorView().findViewWithTag("player_stage");if(!(found instanceof FrameLayout))return false;
    if(!awaitingLiveAutoAdvance)liveAutoAdvanceStatus=null;
    awaitingLiveAutoAdvance=true;awaitingLiveRecoveryChoice=false;livePlayerFailed=true;
    if(liveRecovery!=null){liveRecovery.close();liveRecovery=null;}
    expected.pause();if(playbackMetrics!=null){playbackMetrics.close();playbackMetrics=null;}
    if(playerView!=null){playerView.setKeepScreenOn(false);playerView.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);}
    unavailable((FrameLayout)found,item,liveAutoAdvanceStatus);return true;
  }
  private boolean showLiveRecoveryOptions(Catalog.Item item,ExoPlayer expected){
    if(!playing||currentItem!=item||video!=expected||isFinishing()||isDestroyed())return false;
    View found=getWindow().getDecorView().findViewWithTag("player_stage");
    if(!(found instanceof FrameLayout))return false;
    FrameLayout stage=(FrameLayout)found;
    if(stage.findViewWithTag("live_recovery_options")!=null)return true;
    awaitingLiveRecoveryChoice=true;livePlayerFailed=true;
    if(liveRecovery!=null){liveRecovery.close();liveRecovery=null;}
    expected.pause();
    if(playbackMetrics!=null){playbackMetrics.close();playbackMetrics=null;}
    if(playerView!=null){playerView.setKeepScreenOn(false);playerView.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);}
    if(hideControls!=null){controlHandler.removeCallbacks(hideControls);hideControls=null;}
    if(playerControls!=null)playerControls.setVisibility(View.GONE);
    Catalog.Item alternative=LiveQualityAlternative.find720(item,items);
    FrameLayout cover=new FrameLayout(this);cover.setTag("live_recovery_options");cover.setBackgroundColor(0xf5071729);cover.setClickable(true);
    Runnable retry=()->{if(liveChoiceCurrent(item,expected,stage,cover)){awaitingLiveRecoveryChoice=false;findingOnline=false;liveRetries=new LivePlaybackRecovery.RetryState();resumePaused=false;play(item);}};
    Runnable use720=()->{if(alternative!=null&&liveChoiceCurrent(item,expected,stage,cover)){awaitingLiveRecoveryChoice=false;findingOnline=false;resumePaused=false;play(alternative);}};
    Runnable back=()->{if(liveChoiceCurrent(item,expected,stage,cover))render();};
    LiveRecoveryView options=new LiveRecoveryView(this,item.title,alternative==null?null:alternative.title,retry,use720,back);
    ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.addView(options);
    int width=Math.min(d(540),Math.max(d(240),getResources().getDisplayMetrics().widthPixels-d(24)));
    cover.addView(scroll,new FrameLayout.LayoutParams(width,-2,Gravity.CENTER));
    stage.addView(cover,new FrameLayout.LayoutParams(-1,-1));options.initialFocus().requestFocus();return true;
  }
  private boolean liveChoiceCurrent(Catalog.Item item,ExoPlayer expected,FrameLayout stage,FrameLayout cover){
    return playing&&awaitingLiveRecoveryChoice&&currentItem==item&&video==expected
        &&!isFinishing()&&!isDestroyed()&&stage.findViewWithTag("live_recovery_options")==cover;
  }
  private void setupEpisodePlayback(Catalog.Item item,ExoPlayer activePlayer,FrameLayout stage,boolean restoredEnd){
    episodeController=new EpisodePlaybackController(activePlayer,prefs.getBoolean("series_autoplay",true),new EpisodePlaybackController.Listener(){
      public void onStatus(EpisodePlaybackController.State state){
        if(video!=activePlayer||currentItem!=item||!playing||isFinishing()||isDestroyed())return;
        if(nextEpisodeButton!=null){nextEpisodeButton.setEnabled(!state.loading&&!state.failed&&state.next!=null&&!state.advancing);nextEpisodeButton.setAlpha(nextEpisodeButton.isEnabled()?1f:.5f);}
        if(automaticEpisodeButton!=null)automaticEpisodeButton.setText(state.automatic?"Auto: activada":"Auto: desactivada");
        if(!state.ended){
          View cover=stage.findViewWithTag("episode_end");if(cover!=null)stage.removeView(cover);
          if(episodeEndView!=null){episodeEndView=null;if(playerView!=null){playerView.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);playerView.showController();}}
          return;
        }
        if(hideControls!=null){controlHandler.removeCallbacks(hideControls);hideControls=null;}
        if(playerControls!=null)playerControls.setVisibility(View.GONE);
        if(playerView!=null){playerView.hideController();playerView.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);}
        if(trackDialog!=null){trackDialog.dismiss();trackDialog=null;}
        boolean first=episodeEndView==null;
        if(first){
          FrameLayout cover=new FrameLayout(MainActivity.this);cover.setTag("episode_end");cover.setBackgroundColor(0xe6071729);cover.setClickable(true);
          stage.addView(cover,new FrameLayout.LayoutParams(-1,-1));
          episodeEndView=new EpisodeEndView(MainActivity.this,()->{if(episodeController!=null)episodeController.nextNow();},
              ()->{if(episodeController!=null)episodeController.cancel();},MainActivity.this::toggleEpisodeAutomatic,
              ()->{Catalog.Item parent=new Catalog.Item(item.seriesId,item.seriesTitle,"Series","","",item.artwork);section="Series";render();openItem(parent);});
          cover.setPadding(d(12),d(12),d(12),d(12));
          ScrollView endScroll=new ScrollView(MainActivity.this);endScroll.setFillViewport(false);
          FrameLayout.LayoutParams card=new FrameLayout.LayoutParams(Math.min(d(540),getResources().getDisplayMetrics().widthPixels-d(24)),-2,Gravity.CENTER);cover.addView(endScroll,card);
          endScroll.addView(episodeEndView,new ScrollView.LayoutParams(-1,-2));
        }
        episodeEndView.update(state,()->loadEpisodeQueue(item,activePlayer));
        if(first){EpisodeEndView focusTarget=episodeEndView;focusTarget.post(()->{if(episodeEndView==focusTarget&&video==activePlayer)focusTarget.initialFocus().requestFocus();});}
      }
      public void onNext(Catalog.Item next){if(video==activePlayer&&currentItem==item&&playing&&!isFinishing()&&!isDestroyed())play(next);}
    });
    if(restoredEnd)episodeController.restoreEnded();
    if(episodeQueueClient==client&&episodeQueueSeries.equals(item.seriesId))episodeController.resolve(EpisodeQueue.next(episodeQueue,item));
    else loadEpisodeQueue(item,activePlayer);
    if(activePlayer.getPlaybackState()==Player.STATE_ENDED)episodeController.onPlaybackStateChanged(Player.STATE_ENDED);
  }
  private void toggleEpisodeAutomatic(){
    boolean automatic=!prefs.getBoolean("series_autoplay",true);prefs.edit().putBoolean("series_autoplay",automatic).apply();
    if(episodeController!=null)episodeController.setAutomatic(automatic);
  }
  private void loadEpisodeQueue(Catalog.Item item,ExoPlayer activePlayer){
    final XtreamClient session=client;final EpisodePlaybackController controller=episodeController;
    final int request=++episodeLoadGeneration;
    if(controller==null)return;controller.retrying();
    if(session==null){controller.resolutionFailed();return;}
    new Thread(()->{try{
      List<Catalog.Item> episodes=session.episodes(new Catalog.Item(item.seriesId,item.seriesTitle,"Series","","",item.artwork));
      runOnUiThread(()->{
        if(request!=episodeLoadGeneration||client!=session||video!=activePlayer||episodeController!=controller||currentItem!=item||!playing||isFinishing()||isDestroyed())return;
        episodeQueue=new ArrayList<>(episodes);episodeQueueSeries=item.seriesId;episodeQueueClient=session;
        controller.resolve(EpisodeQueue.next(episodes,item));
      });
    }catch(Exception ignored){runOnUiThread(()->{if(request==episodeLoadGeneration&&video==activePlayer&&episodeController==controller&&!isFinishing()&&!isDestroyed())controller.resolutionFailed();});}}).start();
  }
  private void openTrackOptions(Player player,int type){
    if(video!=player)return;
    if(trackDialog!=null){trackDialog.setOnDismissListener(null);trackDialog.dismiss();}
    trackDialog=PlayerTrackOptions.show(this,player,type,()->{trackDialog=null;if(video==player)showPlayerControls();},value->{if(nativeProfile!=null)nativeProfile.preference(type==C.TRACK_TYPE_AUDIO?"audio":"subtitle",value);});
  }
  private void openLiveAudioOptions(ExoPlayer expected){
    if(video!=expected||currentItem==null||!currentItem.id.startsWith("live"))return;
    if(trackDialog!=null){trackDialog.setOnDismissListener(null);trackDialog.dismiss();trackDialog=null;}
    boolean compatible=prefs.getBoolean(AudioRenderersFactory.COMPATIBLE_KEY,true);
    String[] options={"Elegir pista de audio",compatible?"Usar audio automático":"Activar audio compatible","Información de audio"};
    AlertDialog menu=new AlertDialog.Builder(this).setTitle("Audio · "+(compatible?"Compatible":"Automático"))
      .setItems(options,(dialog,index)->{
        dialog.dismiss();
        if(video!=expected||currentItem==null||!currentItem.id.startsWith("live"))return;
        if(index==0)openTrackOptions(expected,C.TRACK_TYPE_AUDIO);
        else if(index==1){prefs.edit().putBoolean(AudioRenderersFactory.COMPATIBLE_KEY,!compatible).apply();rebuildLivePlayer(currentItem,expected,true);showPlayerControls();}
        else showLiveAudioInformation(expected);
      }).setNegativeButton("Cerrar",null).create();
    menu.setOnDismissListener(dialog->{if(trackDialog==menu)trackDialog=null;if(video==expected)showPlayerControls();});
    trackDialog=menu;menu.show();
  }
  private void showLiveAudioInformation(ExoPlayer expected){
    if(video!=expected||audioDiagnostics==null)return;
    String report=audioDiagnostics.report(UpdateChecker.installedName(this),prefs.getBoolean(AudioRenderersFactory.COMPATIBLE_KEY,true));
    AlertDialog info=new AlertDialog.Builder(this).setTitle("Información de audio").setMessage(report)
      .setPositiveButton("Copiar",(dialog,which)->{
        ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        if(clipboard!=null){clipboard.setPrimaryClip(ClipData.newPlainText("Diagnóstico de audio SNAPTVNOW",report));Toast.makeText(this,"Diagnóstico copiado",Toast.LENGTH_SHORT).show();}
      }).setNegativeButton("Cerrar",null).create();
    info.setOnDismissListener(dialog->{if(trackDialog==info)trackDialog=null;if(video==expected)showPlayerControls();});
    trackDialog=info;info.show();
  }
  private void showBoxBlocked(){
    boxBlocked=true;releaseVideo();playing=false;closeProfile();client=null;logged=false;adGeneration++;if(adNext!=null)controlHandler.removeCallbacks(adNext);adNext=null;items=new ArrayList<>();seen.clear();
    LinearLayout locked=col();locked.setGravity(Gravity.CENTER);locked.setPadding(d(24),d(24),d(24),d(24));locked.setBackgroundColor(NAVY);
    TextView heading=text(BoxPanel.name(),26,CYAN,true);heading.setGravity(Gravity.CENTER);locked.addView(heading);gap(locked,18);
    TextView reason=text(BoxPanel.problem(),18,WHITE,false);reason.setGravity(Gravity.CENTER);locked.addView(reason);gap(locked,20);
    TextView retry=action("Reintentar",this::recreate);locked.addView(retry,new LinearLayout.LayoutParams(d(210),d(52)));gap(locked,10);locked.addView(action("Salir",this::finish));setContentView(locked);retry.requestFocus();
  }
  private void watchBox(){
    if(!BoxPanel.enabled)return;final int generation=++boxGeneration;
    if(boxTick!=null)controlHandler.removeCallbacks(boxTick);
    boxTick=new Runnable(){public void run(){
      if(generation!=boxGeneration||isFinishing()||isDestroyed())return;
      final String previous=BoxPanel.brand().toString();
      new Thread(()->{try{BoxPanel.refresh();}catch(Exception ignored){}
        runOnUiThread(()->{
          if(generation!=boxGeneration||isFinishing()||isDestroyed())return;
          if(!BoxPanel.authorized())showBoxBlocked();
          else if(boxBlocked){recreate();return;}
          else {
            if(client!=null){try{List<String> servers=AppConfig.parseServers(BoxPanel.configuration().getJSONArray("servers"));if(!servers.contains(client.server().replaceAll("/$",""))){releaseVideo();playing=false;closeProfile();client=null;logged=false;recreate();return;}}catch(Exception ignored){}}
            if(!playing&&!previous.equals(BoxPanel.brand().toString()))render();loadAdvertisement();UpdateChecker.check(MainActivity.this);
          }
          controlHandler.postDelayed(this,300000);
        });
      },"boxpanel-state").start();
    }};controlHandler.post(boxTick);
  }
  @Override protected void onDestroy(){foreground=false;adGeneration++;if(adNext!=null)controlHandler.removeCallbacks(adNext);adNext=null;adView=null;adBitmap=null;adSlides=new ArrayList<>();boxGeneration++;if(boxTick!=null)controlHandler.removeCallbacks(boxTick);searchGeneration++;if(searchDebounce!=null)controlHandler.removeCallbacks(searchDebounce);searchExecutor.shutdownNow();releaseVideo();closeProfile();super.onDestroy();}
  private String playbackAccount(){return client!=null?AccountFavorites.scope(client.server(),client.username()):"demo";}
  private void pauseLabel(TextView button,boolean playingNow){button.setText(playingNow?"❚❚":"▶");}
  @Override public boolean dispatchKeyEvent(KeyEvent event){if((awaitingLiveRecoveryChoice||awaitingLiveAutoAdvance)&&liveTransportKey(event.getKeyCode()))return true;if(playing&&episodeController!=null&&event.getKeyCode()==KeyEvent.KEYCODE_MEDIA_NEXT){if(event.getAction()==KeyEvent.ACTION_DOWN)episodeController.nextNow();return true;}if(playing&&episodeEndView==null&&vodSession!=null&&playerView!=null&&VodPlayerControls.dispatchKeyEvent(playerView,event))return true;return super.dispatchKeyEvent(event);}
  private boolean liveTransportKey(int code){return code==KeyEvent.KEYCODE_MEDIA_PLAY||code==KeyEvent.KEYCODE_MEDIA_PAUSE||code==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||code==KeyEvent.KEYCODE_MEDIA_STOP||code==KeyEvent.KEYCODE_MEDIA_NEXT||code==KeyEvent.KEYCODE_MEDIA_PREVIOUS||code==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD||code==KeyEvent.KEYCODE_MEDIA_REWIND;}
  @Override public boolean onKeyDown(int code,KeyEvent event){if(playing&&(code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_DOWN)){showPlayerControls();}return super.onKeyDown(code,event);}
  private void rememberPlayback(){
    if(video!=null)resumeTrackParameters=video.getTrackSelectionParameters();if(playing&&video!=null){resumeEpisodeEnded=episodeController!=null&&episodeController.state().ended;resumePosition=vodSession!=null?vodSession.lifecyclePosition():Math.max(0,video.getCurrentPosition());resumePaused=!video.getPlayWhenReady()||(vodSession!=null&&video.getPlaybackState()==Player.STATE_ENDED);}}
  @Override public void onConfigurationChanged(Configuration config){super.onConfigurationChanged(config);if(playing&&currentItem!=null){rememberPlayback();play(currentItem);}else render();}
  @Override protected void onStart(){
    super.onStart();
    if(playing&&video==null&&currentItem!=null){
      Catalog.Item item=currentItem;
      if(item.id.startsWith("live"))play(item);
      else withFreshProgress(()->{
        if(playing&&video==null&&currentItem==item){
          if(applyProgress(item)){
            resumePosition=playbackHistory.position(playbackAccount(),item.id);
            resumeEpisodeEnded=EpisodeQueue.isEpisode(item)&&playbackHistory.completed(playbackAccount(),item.id);
          }
          play(item);
        }
      });
    }
  }
  @Override protected void onStop(){cancelProfileOpen();rememberPlayback();releaseVideo();super.onStop();}
  @Override public void onBackPressed(){if(playing){render();return;}if(section.equals("Buscar")){if(searchInput!=null&&searchInput.hasFocus()){searchInput.leaveEditor();return;}section=searchOrigin;render();return;}if(logged&&!section.equals("Inicio")){section="Inicio";render();return;}super.onBackPressed();}
}

