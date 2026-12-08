package com.clanopoly;
import com.google.inject.Provides;
import com.google.gson.*;
import javax.inject.Inject;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.io.BufferedReader;
import java.io.IOException;
import okhttp3.OkHttpClient;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import javax.swing.JOptionPane;
import javax.swing.Timer;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.api.*;
import net.runelite.api.events.*;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.*;
import net.runelite.client.plugins.loottracker.LootReceived;
import net.runelite.client.game.ItemStack;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.util.Filepath;
import net.runelite.client.util.Text;
@PluginDescriptor(name="Clanopoly",internalName="clanopoly",description="Opt-in XP, loot, raid reward and named pet tracking for clan events")
public class ClanopolyPlugin extends Plugin {
 @Inject private Client client;
 @Inject private ClanopolyConfig config;
 @Inject private Gson gson;
 @Inject private ItemManager itemManager;
 @Inject private SpriteManager spriteManager;
 @Inject private ClientToolbar toolbar;
 private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(ClanopolyPlugin.class);
 private final Map<Skill,Integer> baseline=new EnumMap<>(Skill.class);
 private static final String LINK_ORIGIN="https://clanopoly-api.onrender.com";
 private Filepath sessionFile() throws IOException {
  return getPluginDirectory().joinSegment("discord-session");
 }
 private volatile String linkToken="";
 private volatile LinkedEvent linkedEvent;
 private volatile boolean connected;
 private boolean linkBusy;
 private long nextDiscovery;
 private List<LinkedEvent> eventChoices=List.of();
 private String chosenEvent="";
 private List<String> assignedNames=List.of();
 private Timer linkTimer;
 private static final Set<String> RAIDS=Set.of("Chambers of Xeric","Theatre of Blood","Tombs of Amascut","The Fractured Archive");
 private final Set<String> petCandidates=new LinkedHashSet<>();
 private int petNoticeTick=-100, lootNoticeTick=-100;
 @Inject private OkHttpClient runeLiteHttp;
 private OkHttpClient http;
 private volatile ScheduledExecutorService worker;
 private static final MediaType JSON=MediaType.parse("application/json");
 private static final RequestBody EMPTY_BODY=RequestBody.create(null,new byte[0]);

 private static final class HttpResult {
  final int status;
  final String body;
  HttpResult(int status,String body){this.status=status;this.body=body;}
 }

 private HttpResult send(Request request,boolean readBody) throws IOException {
  try(Response response=http.newCall(request).execute()){
   ResponseBody body=response.body();
   return new HttpResult(response.code(),readBody&&body!=null?body.string():"");
  }
 }
 private volatile String signedInName;
 private volatile ExecutorService dashboardWorker;
 private ClanopolyPanel panel;
 private NavigationButton navigation;
 private final AtomicReference<ExecutorService> dashboardPending=new AtomicReference<>();
 @Provides ClanopolyConfig config(ConfigManager manager){return manager.getConfig(ClanopolyConfig.class);}
 @Override protected void startUp(){
  baseline.clear();
  signedInName=null;
  http=runeLiteHttp.newBuilder().callTimeout(8,TimeUnit.SECONDS)
      .followRedirects(false).followSslRedirects(false).build();
  ScheduledExecutorService active=Executors.newSingleThreadScheduledExecutor();
  trackingSlots=new Semaphore(128);
  dashboardWorker=Executors.newSingleThreadExecutor();
  worker=active;
  linkToken="";
  linkedEvent=null;
  connected=false;
  nextDiscovery=0;
  try(BufferedReader reader=sessionFile().openBufferedReader()){
   String stored=reader.readLine();
   if(stored!=null&&stored.trim().matches("[A-Za-z0-9_-]{43}"))linkToken=stored.trim();
  }catch(java.io.IOException ignored){}
  SwingUtilities.invokeLater(()->{
   if(worker!=active)return;
   panel=new ClanopolyPanel(this::refreshConnectionAndDashboard,this::openBoard,this::toggleConnection,this::chooseEvent,spriteManager,itemManager);
   linkTimer=new Timer(2000,event->discoverEvents());
   linkTimer.start();
   discoverEvents();
   refreshDashboard();
   navigation=NavigationButton.builder().tooltip("Clanopoly").priority(8).icon(toolbarIcon()).panel(panel).build();
   toolbar.addNavigation(navigation);
  });
 }
 @Override protected void shutDown(){
  baseline.clear();
  ExecutorService active=worker;
  worker=null;
  if(active!=null)active.shutdownNow();
  ExecutorService dashboard=dashboardWorker;
  dashboardWorker=null;
  if(dashboard!=null){
   dashboardPending.compareAndSet(dashboard,null);
   dashboard.shutdownNow();
  }
  SwingUtilities.invokeLater(()->{
   if(linkTimer!=null)linkTimer.stop();
   linkTimer=null;
   linkBusy=false;
   if(panel!=null)panel.onDeactivate();
   if(navigation!=null)toolbar.removeNavigation(navigation);
   navigation=null;
   panel=null;
  });
 }

 private static BufferedImage toolbarIcon(){
  BufferedImage image=new BufferedImage(24,24,BufferedImage.TYPE_INT_ARGB);
  var graphics=image.createGraphics();
  try{
   graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
   graphics.setColor(new Color(28,49,39));
   graphics.fillRoundRect(0,0,24,24,7,7);
   graphics.setColor(new Color(232,193,117));
   graphics.drawRoundRect(1,1,21,21,6,6);
   graphics.fillPolygon(new int[]{12,20,12,4},new int[]{3,10,21,10},4);
   graphics.setColor(new Color(64,136,102));
   graphics.fillPolygon(new int[]{12,17,12,7},new int[]{6,10,17,10},4);
   graphics.setColor(new Color(153,219,171));
   graphics.fillPolygon(new int[]{12,12,7},new int[]{6,17,10},3);
  }finally{graphics.dispose();}
  return image;
 }

 private static final class LinkedEvent {
  final String id,name,player,team,status;
  LinkedEvent(JsonObject row){
   id=row.get("id").getAsString();
   name=row.get("name").getAsString();
   player=row.get("player").getAsString();
   team=row.get("team").getAsString();
   status=row.get("status").getAsString();
  }
  @Override public String toString(){return name+" · "+team+("finished".equals(status)?" (finished)":"");}
 }

 private boolean automaticMode(){return config.endpoint().equals(LINK_ORIGIN)&&!linkToken.isEmpty();}
 private boolean automaticAccount(){
  LinkedEvent event=linkedEvent;
  String name=signedInName;
  return automaticMode()&&connected&&event!=null&&name!=null&&normalize(event.player).equals(normalize(name));
 }
 private String eventId(){
  if(!automaticMode())return config.event();
  LinkedEvent event=linkedEvent;
  return event!=null&&automaticAccount()?event.id:"";
 }
 private String playerToken(){return automaticMode()?linkToken:config.token();}
 private boolean trackingEnabled(){return automaticMode()?automaticAccount():config.enabled();}

 private HttpResult linkRequest(String path,String method,String token) throws IOException {
  return send(new Request.Builder().url(LINK_ORIGIN+path).header("X-Player-Token",token)
      .method(method,"POST".equals(method)?EMPTY_BODY:null).build(),true);
 }

 private void toggleConnection(){
  ExecutorService active=dashboardWorker;
  if(active==null||panel==null||linkBusy)return;
  if(!config.endpoint().equals(LINK_ORIGIN)){
   panel.unavailable("Discord connection is available on the official Clanopoly server.");
   return;
  }
  String oldToken=linkToken;
  boolean disconnect=connected;
  linkBusy=true;
  connected=false;
  linkedEvent=null;
  eventChoices=List.of();
  assignedNames=List.of();
  chosenEvent="";
  linkToken="";
  panel.connectionControls(false,false,false);
  panel.unavailable(disconnect?"Disconnecting…":"Opening Discord…");
  active.execute(()->{
   try{
    if(disconnect)sessionFile().deleteIfExists();
    if(!oldToken.isEmpty()){
     try{linkRequest("/runelite/connect","DELETE",oldToken);}
     catch(java.io.IOException ignored){}
    }
    if(disconnect){
     SwingUtilities.invokeLater(()->{if(dashboardWorker==active&&panel!=null)panel.unavailable("Connect Discord to find your assigned event.");});
     return;
    }
    HttpResult response=linkRequest("/runelite/connect","POST","");
    if(response.status!=200){
     SwingUtilities.invokeLater(()->{if(dashboardWorker==active&&panel!=null)panel.unavailable(
       response.status==503?"Discord connection is awaiting server setup.":"Could not start the Discord connection. Try again.");});
     return;
    }
    JsonObject data=gson.fromJson(response.body,JsonObject.class);
    String token=data.get("token").getAsString();
    URI url=URI.create(data.get("authorize").getAsString());
    if(!token.matches("[A-Za-z0-9_-]{43}")||!"https".equals(url.getScheme())||!"discord.com".equals(url.getAuthority())
       ||!"/oauth2/authorize".equals(url.getPath()))throw new IllegalArgumentException("Invalid browser connection");
    SwingUtilities.invokeLater(()->{
     if(dashboardWorker!=active||panel==null)return;
     linkToken=token;
     nextDiscovery=0;
     panel.connectionControls(false,true,false);
     panel.unavailable("Approve Clanopoly in your browser. This panel will update after you connect.");
     net.runelite.client.util.LinkBrowser.browse(url.toString());
    });
   }catch(Exception ex){
    SwingUtilities.invokeLater(()->{if(dashboardWorker==active&&panel!=null)panel.unavailable("Could not connect to Discord. Try again.");});
   }finally{
    SwingUtilities.invokeLater(()->{if(dashboardWorker==active)linkBusy=false;});
   }
  });
 }

 private void discoverEvents(){
  ExecutorService active=dashboardWorker;
  if(active==null||panel==null||!automaticMode()||linkBusy)return;
  long now=System.currentTimeMillis();
  if(now<nextDiscovery)return;
  nextDiscovery=now+(connected?10000:2000);
  String token=linkToken;
  linkBusy=true;
  active.execute(()->{
   try{
    HttpResult response=linkRequest("/runelite/events","POST",token);
    if(response.status==403){
     sessionFile().deleteIfExists();
     SwingUtilities.invokeLater(()->{
      if(dashboardWorker!=active||!token.equals(linkToken)||panel==null)return;
      linkedEvent=null;
      linkToken="";
      connected=false;
      panel.connectionControls(false,false,false);
      panel.unavailable("Discord connection expired. Select Connect Discord to try again.");
     });
     return;
    }
    if(response.status!=200)return;
    JsonObject result=gson.fromJson(response.body,JsonObject.class);
    if(!result.get("connected").getAsBoolean())return;
    if(!connected){
     Filepath file=sessionFile();
     file.getParent().createDirectories();
     file.write(token);
    }
    List<LinkedEvent> events=new ArrayList<>();
    for(JsonElement row:result.getAsJsonArray("events"))events.add(new LinkedEvent(row.getAsJsonObject()));
    SwingUtilities.invokeLater(()->{
     if(dashboardWorker!=active||!token.equals(linkToken)||panel==null)return;
     connected=true;
     updateEventChoices(events);
    });
   }catch(Exception ex){log.warn("Clanopoly Discord connection check failed");}
   finally{SwingUtilities.invokeLater(()->{if(dashboardWorker==active)linkBusy=false;});}
  });
 }

 private void updateEventChoices(List<LinkedEvent> events){
  String name=signedInName;
  List<LinkedEvent> matches=new ArrayList<>();
  if(name!=null){
   for(LinkedEvent event:events)if(normalize(name).equals(normalize(event.player)))matches.add(event);
  }
  assignedNames=events.stream().map(event->event.player).distinct().collect(java.util.stream.Collectors.toList());
  List<LinkedEvent> live=new ArrayList<>(),drafts=new ArrayList<>();
  for(LinkedEvent event:matches){
   if("live".equals(event.status))live.add(event);
   else if("draft".equals(event.status))drafts.add(event);
  }
  eventChoices=!live.isEmpty()?live:!drafts.isEmpty()?drafts:matches;
  linkedEvent=eventChoices.stream().filter(event->event.id.equals(chosenEvent)).findFirst()
      .orElse(eventChoices.size()==1?eventChoices.get(0):null);
  panel.connectionControls(true,false,eventChoices.size()>1);
  refreshDashboard();
 }

 private void refreshConnectionAndDashboard(){
  nextDiscovery=0;
  discoverEvents();
  refreshDashboard();
 }

 private void chooseEvent(){
  if(panel==null||eventChoices.size()<2)return;
  Object choice=JOptionPane.showInputDialog(panel,"Which board do you want to track?","Clanopoly event",
      JOptionPane.PLAIN_MESSAGE,null,eventChoices.toArray(),linkedEvent);
  if(choice instanceof LinkedEvent){
   linkedEvent=(LinkedEvent)choice;
   chosenEvent=linkedEvent.id;
   refreshDashboard();
  }
 }

 private void refreshDashboard(){
  ClanopolyPanel target=panel;
  ExecutorService active=dashboardWorker;
  String origin=config.endpoint(),game=eventId(),token=playerToken();
  if(target==null||active==null)return;
  if(!trackingEnabled()||game.isEmpty()||token.isEmpty()){
   if(linkBusy&&!connected)return;
   if(automaticMode()){
    target.unavailable(!connected?"Approve Clanopoly in your browser to connect Discord."
        :signedInName==null?"Log in to RuneScape to find your team."
        :eventChoices.size()>1?"Choose the event you want to track."
        :assignedNames.isEmpty()?"Discord is connected, but this Discord account has no team assignment. Check the event roster in Discord."
        :"Signed in as "+signedInName+". This Discord account has boards for "+String.join(", ",assignedNames)+".");
   }else{
    target.unavailable("Connect Discord to find your event and enable account, XP, and drop tracking.");
   }
   return;
  }
  URI base;
  try{base=eventOrigin(origin,game);}
  catch(IllegalArgumentException ex){
   target.unavailable("Check the API origin and event ID.");
   return;
  }
  if(!dashboardPending.compareAndSet(null,active))return;
  try{
   active.execute(()->{
    try{
     URI url=base.resolve("/games/"+game+"/dashboard");
     HttpResult response=send(new Request.Builder().url(url.toString())
       .header("X-Player-Token",token).build(),true);
     if(response.status==200){
      JsonObject data=gson.fromJson(response.body,JsonObject.class);
      updateDashboard(target,active,origin,game,token,()->{
       try{target.showEvent(data,signedInName);}
       catch(RuntimeException ex){target.unavailable("Could not read event data.");}
      });
     }else{
      String message=response.status==403?"Check your tracking token.":"Could not load this event.";
      updateDashboard(target,active,origin,game,token,()->target.unavailable(message));
     }
    }catch(Exception ex){
     updateDashboard(target,active,origin,game,token,()->target.unavailable("Could not reach the event."));
    }finally{dashboardPending.compareAndSet(active,null);}
   });
  }catch(RejectedExecutionException ex){
   dashboardPending.compareAndSet(active,null);
  }
 }

 private void updateDashboard(ClanopolyPanel target,ExecutorService active,String origin,String game,String token,Runnable update){
  SwingUtilities.invokeLater(()->{
   if(panel==target&&dashboardWorker==active&&trackingEnabled()&&origin.equals(config.endpoint())
      &&game.equals(eventId())&&token.equals(playerToken()))update.run();
  });
 }

 private void openBoard(){
  String game=eventId();
  try{
   URI origin=eventOrigin(config.endpoint(),game);
   net.runelite.client.util.LinkBrowser.browse(origin.resolve("/play/"+game).toString());
  }catch(IllegalArgumentException ex){
   refreshDashboard();
  }
 }

 private static URI eventOrigin(String origin,String game){
  URI base=URI.create(origin);
  if(!"https".equals(base.getScheme())||base.getHost()==null||base.getUserInfo()!=null
     ||base.getQuery()!=null||base.getFragment()!=null
     ||!(base.getPath().isEmpty()||base.getPath().equals("/"))||!game.matches("[A-Za-z0-9_-]{1,100}")){
   throw new IllegalArgumentException("Invalid API origin or event ID");
  }
  return base;
 }
 @Subscribe public void onGameStateChanged(GameStateChanged e){
  if(e.getGameState()!=GameState.LOGGED_IN)signedInName=null;
  baseline.clear();
  petCandidates.clear();
  petNoticeTick=lootNoticeTick=-100;
 }

 @Subscribe public void onChatMessage(ChatMessage event){
  if(!trackingEnabled()||client.getGameState()!=GameState.LOGGED_IN||client.getLocalPlayer()==null)return;
  if(event.getType()!=ChatMessageType.GAMEMESSAGE&&event.getType()!=ChatMessageType.SPAM)return;
  String message=Text.removeTags(event.getMessage()).trim();
  int tick=client.getTickCount();
  if(message.startsWith("You have a funny feeling like you")||message.startsWith("You feel something weird sneaking")){
   petNoticeTick=tick;
  }else if(message.startsWith("Untradeable drop: ")){
   if(tick-lootNoticeTick>1)petCandidates.clear();
   lootNoticeTick=tick;
   String item=message.substring("Untradeable drop: ".length()).trim();
   if(!item.isEmpty()&&item.length()<=200&&petCandidates.size()<8)petCandidates.add(item);
  }
 }

 @Subscribe public void onGameTick(GameTick event){
  Player local=client.getLocalPlayer();
  String nextName=client.getGameState()==GameState.LOGGED_IN&&local!=null?local.getName():null;
  if(!Objects.equals(nextName,signedInName)){
   signedInName=nextName;
   SwingUtilities.invokeLater(()->{nextDiscovery=0;discoverEvents();});
  }
  if(!trackingEnabled()||signedInName==null){
   petCandidates.clear();
   petNoticeTick=lootNoticeTick=-100;
   return;
  }
  int now=client.getTickCount();
  if(petCandidates.isEmpty()||now-Math.max(lootNoticeTick,petNoticeTick)<1)return;
  if(Math.abs(petNoticeTick-lootNoticeTick)<=1&&now-petNoticeTick<=3){
   JsonObject report=new JsonObject();
   report.addProperty("type","pet");
   report.addProperty("amount",1);
   JsonArray names=new JsonArray();
   petCandidates.forEach(names::add);
   report.add("candidates",names);
   enqueue(config.endpoint(),eventId(),playerToken(),client.getLocalPlayer().getName(),
           "events",report,System.currentTimeMillis()/1000.0);
   petNoticeTick=lootNoticeTick=-100;
   petCandidates.clear();
  }else if(now-lootNoticeTick>1){
   petCandidates.clear();
  }
 }

 @Subscribe public void onStatChanged(StatChanged e){
  if(client.getGameState()!=GameState.LOGGED_IN || !trackingEnabled()){baseline.clear();return;}
  Integer old=baseline.put(e.getSkill(),e.getXp());
  if(old==null || e.getXp()<=old || client.getLocalPlayer()==null)return;
  String name=client.getLocalPlayer().getName(), origin=config.endpoint(), game=eventId(), token=playerToken(), skill=e.getSkill().getName();
  int delta=e.getXp()-old; double occurred=System.currentTimeMillis()/1000.0;
  JsonObject report=new JsonObject();
  report.addProperty("type","xp");
  report.addProperty("source",skill);
  report.addProperty("amount",delta);
  enqueue(origin,game,token,name,"events",report,occurred);
 }
 @Subscribe public void onLootReceived(LootReceived e){
  if(!trackingEnabled() || client.getGameState()!=GameState.LOGGED_IN || client.getLocalPlayer()==null)return;
  String name=client.getLocalPlayer().getName(), origin=config.endpoint(), game=eventId(), token=playerToken(), source=e.getName();
  double occurred=System.currentTimeMillis()/1000.0;
  JsonArray items=new JsonArray();
  for(ItemStack stack:e.getItems()){
   if(stack.getQuantity()<=0)continue;
   JsonObject drop=new JsonObject();
   drop.addProperty("item",itemManager.getItemComposition(stack.getId()).getName());
   drop.addProperty("amount",stack.getQuantity());
   drop.addProperty("item_id",stack.getId());
   items.add(drop);
  }
  if(items.size()==0)return;
  JsonObject report=new JsonObject();
  if("Fractured Archive".equals(source))source="The Fractured Archive";
  report.addProperty("source",source);
  if(RAIDS.contains(source))report.addProperty("raid_completion",true);
  report.add("items",items);
  enqueue(origin,game,token,name,"loot",report,occurred);
 }
 private volatile Semaphore trackingSlots=new Semaphore(128);

 private void enqueue(String origin,String game,String token,String name,String route,JsonObject report,double occurred){
  LinkedEvent selected=linkedEvent;
  if(automaticMode()&&selected!=null&&"finished".equals(selected.status))return;
  ScheduledExecutorService active=worker;
  Semaphore slots=trackingSlots;
  if(active==null)return;
  if(!slots.tryAcquire()){
   log.warn("Clanopoly tracking queue full; report not queued");
   return;
  }
  report.addProperty("id",UUID.randomUUID().toString());
  report.addProperty("occurred_at",occurred);
  try{
   active.execute(()->submit(active,slots,origin,game,token,name,route,report,occurred,0));
  }catch(RejectedExecutionException ex){slots.release();}
 }

 private void submit(ScheduledExecutorService active,Semaphore slots,String origin,String game,String token,
                      String name,String route,JsonObject report,double occurred,int attempt){
  boolean retryScheduled=false;
  try{
   if(worker!=active||!activeTracking(origin,game,token))return;
   String url=eventOrigin(origin,game).resolve("/games/"+game).toString();
   JsonObject payload=report.deepCopy();
   if("loot".equals(route)){
    payload.addProperty("player_name",name);
   }else{
    HttpResult me=sendTracking(new Request.Builder().url(url+"/me").header("X-Player-Token",token).build(),true);
    if(me.status!=200)return;
    JsonObject player=gson.fromJson(me.body,JsonObject.class);
    if(!"live".equals(player.get("status").getAsString())||!normalize(name).equals(normalize(player.get("name").getAsString())))return;
    JsonObject state=player.getAsJsonObject("state");
    if(occurred<state.get("entered").getAsDouble()||state.get("visit").getAsInt()==0)return;
    if(payload.has("candidates")&&!resolvePet(player,payload))return;
    payload.addProperty("visit",state.get("visit").getAsInt());
   }
   if(worker!=active||!activeTracking(origin,game,token))return;
   HttpResult result=sendTracking(new Request.Builder().url(url+"/"+route)
       .header("X-Player-Token",token).post(RequestBody.create(JSON,gson.toJson(payload))).build(),false);
   if(result.status!=200)log.warn("Clanopoly event not accepted (HTTP {})",result.status);
   else if("loot".equals(route)||payload.has("item")){
    SwingUtilities.invokeLater(()->{if(worker==active&&panel!=null)panel.refreshIfActive();});
   }
  }catch(IOException ex){
   if(attempt<3&&worker==active){
    try{
     active.schedule(()->submit(active,slots,origin,game,token,name,route,report,occurred,attempt+1),
         500L<<attempt,TimeUnit.MILLISECONDS);
     retryScheduled=true;
    }catch(RejectedExecutionException ignored){}
   }else if(worker==active)log.warn("Clanopoly tracking request failed");
  }catch(RuntimeException ex){
   log.warn("Clanopoly tracking request failed");
  }finally{
   if(!retryScheduled)slots.release();
  }
 }

 private boolean activeTracking(String origin,String game,String token){
  return !token.isEmpty()&&!game.isEmpty()&&trackingEnabled()
      &&token.equals(playerToken())&&game.equals(eventId())&&origin.equals(config.endpoint());
 }

 private HttpResult sendTracking(Request request,boolean readBody) throws IOException {
  HttpResult result=send(request,readBody);
  if(result.status==408||result.status==429||result.status>=500)throw new IOException("Transient Clanopoly response");
  return result;
 }

 static boolean resolvePet(JsonObject player,JsonObject report){
  JsonArray names=report.remove("candidates").getAsJsonArray();
  JsonObject tile=player.getAsJsonObject("tile");
  JsonArray rules=new JsonArray();
  rules.add(tile.get("objective"));
  if(tile.has("bonuses"))tile.getAsJsonArray("bonuses").forEach(rules::add);
  if(player.getAsJsonObject("state").has("special_objective"))
   rules.add(player.getAsJsonObject("state").get("special_objective"));
  String item=null,source=null;
  for(JsonElement element:rules){
   if(!element.isJsonObject())continue;
   JsonObject rule=element.getAsJsonObject();
   if(!"pet".equals(rule.get("type").getAsString())||!rule.has("items"))continue;
   for(JsonElement expected:rule.getAsJsonArray("items")){
    for(JsonElement candidate:names){
     if(!expected.getAsString().equalsIgnoreCase(candidate.getAsString()))continue;
     String nextItem=expected.getAsString(),nextSource=rule.get("source").getAsString();
     if(item!=null&&(!item.equals(nextItem)||!source.equals(nextSource)))return false;
     item=nextItem;source=nextSource;
    }
   }
  }
  if(item==null)return false;
  report.addProperty("item",item);
  report.addProperty("source",source);
  return true;
 }

 static String normalize(String s){return s.replace('_',' ').replace('-',' ').replace('\u00a0',' ').trim().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);}
}
