package com.snaptvnow.tv;

import android.os.Handler;
import android.os.Looper;
import android.net.Uri;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.PlaybackException;
import androidx.media3.datasource.HttpDataSource;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.json.JSONObject;

/** Saves the current VOD before teardown and restores it before Media3 prepares the source. */
final class VodPlaybackSession implements Player.Listener {
  static final long CHECKPOINT_INTERVAL_MS = 5_000;
  private final Player player;
  private final PlaybackHistory history;
  private final String account, contentId;
  private final Runnable checkpointSaved;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private boolean reachedReady, completed, closed;
  private boolean retryPending;
  private boolean managedEntry, pausedLeaseMayExpire, reopenedPausedLease;
  private static final long STABLE_PROGRESS_MS = 30_000;
  private long progressAfterRecovery = -1;
  private int retries;
  private MediaItem mediaItem;
  private long retryPosition;
  private long requestedStartPosition;
  private long lastSavedPosition;
  private final Runnable reconnect = this::reconnect;
  private void reconnect(){
    if(closed||!retryPending||!player.getPlayWhenReady()
        ||player.getPlaybackSuppressionReason()!=Player.PLAYBACK_SUPPRESSION_REASON_NONE)return;
    retryPending=false;reachedReady=false;requestedStartPosition=retryPosition;
    // Reopen the source and its extractor at the same timestamp. Retrying only
    // the failed byte range can retain incomplete MP4 metadata from startup.
    player.setMediaItem(mediaItem,requestedStartPosition);player.prepare();
  }
  private final Runnable checkpoint = new Runnable() {
    @Override public void run() {
      if (closed) return;
      save(false);
      handler.postDelayed(this, CHECKPOINT_INTERVAL_MS);
    }
  };

  VodPlaybackSession(Player player, PlaybackHistory history, String account, String contentId) {
    this(player, history, account, contentId, () -> {});
  }

  VodPlaybackSession(Player player, PlaybackHistory history, String account, String contentId,
      Runnable checkpointSaved) {
    this.player = player;
    this.history = history;
    this.account = account;
    this.contentId = contentId;
    this.checkpointSaved = checkpointSaved;
  }

  void start(MediaItem item, long lifecyclePosition, boolean paused) {
    mediaItem=item;
    managedEntry=isManagedVodEntry(item);
    requestedStartPosition = lifecyclePosition >= 0
        ? lifecyclePosition : history.position(account, contentId);
    lastSavedPosition = requestedStartPosition;
    player.addListener(this);
    player.setMediaItem(item, requestedStartPosition);
    player.setPlayWhenReady(!paused);
    player.prepare();
    handler.postDelayed(checkpoint, CHECKPOINT_INTERVAL_MS);
  }

  @Override public void onPlaybackStateChanged(int state) {
    if (closed) return;
    if (state == Player.STATE_READY) {
      cancelRecovery();
      reachedReady = true;
      if ((reopenedPausedLease || retries > 0) && progressAfterRecovery < 0)
        progressAfterRecovery = player.getCurrentPosition();
      long duration = player.getDuration();
      // A provider may replace the file under an existing ID with a shorter file.
      if (requestedStartPosition > 0 && duration > 0 && requestedStartPosition >= duration) {
        history.reset(account, contentId);
        lastSavedPosition = 0;
        player.seekTo(0);
        checkpointSaved.run();
      }
      requestedStartPosition = -1;
    } else if (state == Player.STATE_ENDED) {
      cancelRecovery();
      completed = true;
      history.complete(account, contentId);
      checkpointSaved.run();
    }
  }

  @Override public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
    if (closed) return;
    if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
        && managedEntry && reachedReady && !reopenedPausedLease) {
      pausedLeaseMayExpire = true;
    }
    if(playWhenReady && reachedReady && (pausedLeaseMayExpire || reopenedPausedLease || retries>0))
      progressAfterRecovery=player.getCurrentPosition();
    if (!playWhenReady) saveNow();
    if(!playWhenReady)handler.removeCallbacks(reconnect);
    else if(retryPending){handler.removeCallbacks(reconnect);handler.postDelayed(reconnect,500);}
  }
  @Override public void onPlaybackSuppressionReasonChanged(int reason){
    if(!closed&&retryPending&&reason==Player.PLAYBACK_SUPPRESSION_REASON_NONE&&player.getPlayWhenReady()){
      handler.removeCallbacks(reconnect);handler.postDelayed(reconnect,500);
    }
  }

  /** Called only after Media3 reports a terminal load error, never during an
   * advancing download. Bounded per viewing; no changes to account or title. */
  boolean recover(PlaybackException error){
    if(closed||completed||mediaItem==null){cancelRecovery();return false;}
    boolean expired=expiredPlaybackLease(error);
    if(expired && retryPending && reopenedPausedLease)return true;
    boolean reopenLease=expired && pausedLeaseMayExpire && !reopenedPausedLease;
    if(!reopenLease&&!retryable(error)){cancelRecovery();return false;}
    if(retryPending)return true;
    if(!reopenLease&&retries>=2){cancelRecovery();return false;}
    retryPosition=lifecyclePosition();
    if(reopenLease && retryPosition==0 && lastSavedPosition>0) {
      // An idle player can report zero after a load error. Pause already saved the bookmark.
      retryPosition=lastSavedPosition;
    } else saveNow();
    reachedReady=false;requestedStartPosition=retryPosition;retryPending=true;
    progressAfterRecovery=-1;
    if(reopenLease){pausedLeaseMayExpire=false;reopenedPausedLease=true;}
    else retries++;
    if(player.getPlayWhenReady())handler.postDelayed(reconnect,reopenLease||retries==1?500:1500);
    return true;
  }
  private static boolean isManagedVodEntry(MediaItem item){
    if(item==null||item.localConfiguration==null)return false;
    Uri uri=item.localConfiguration.uri;
    if(uri.getEncodedQuery()!=null||uri.getEncodedFragment()!=null
        ||!ProfileReference.managed(uri.buildUpon().encodedPath("").build().toString()))return false;
    List<String> path=uri.getPathSegments();
    return path.size()==4 && ("series".equals(path.get(0))||"exclusive".equals(path.get(0))||"movie".equals(path.get(0)));
  }
  private static boolean expiredPlaybackLease(PlaybackException error){
    HttpDataSource.InvalidResponseCodeException http=httpError(error);
    if(http==null||http.responseCode!=410||http.responseBody.length==0||http.responseBody.length>4096)return false;
    try{
      return "playback_expired".equals(new JSONObject(new String(http.responseBody,StandardCharsets.UTF_8)).optString("error"));
    }catch(org.json.JSONException ignored){return false;}
  }
  private static HttpDataSource.InvalidResponseCodeException httpError(PlaybackException error){
    if(error==null||error.errorCode!=PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)return null;
    Throwable cause=error;
    for(int depth=0;cause!=null&&depth<12;depth++,cause=cause.getCause())
      if(cause instanceof HttpDataSource.InvalidResponseCodeException)return (HttpDataSource.InvalidResponseCodeException)cause;
    return null;
  }
  private static boolean retryable(PlaybackException error){
    if(error==null)return false;
    if(error.errorCode==PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
        ||error.errorCode==PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)return true;
    HttpDataSource.InvalidResponseCodeException http=httpError(error);
    return http!=null&&(http.responseCode==408||http.responseCode==429||http.responseCode>=500&&http.responseCode<=599);
  }
  private void cancelRecovery(){retryPending=false;handler.removeCallbacks(reconnect);}

  @Override public void onPositionDiscontinuity(
      Player.PositionInfo oldPosition, Player.PositionInfo newPosition, int reason) {
    if (reason == Player.DISCONTINUITY_REASON_SEEK) {
      if(progressAfterRecovery>=0)progressAfterRecovery=player.getCurrentPosition();
      if (completed) lastSavedPosition = -1;
      completed = false;
      saveNow();
    }
  }

  private void save(boolean flush) {
    // Preparing/failed startup often reports zero. Preserve the old bookmark until playback is ready.
    if (closed || completed || !reachedReady) return;
    long position = player.getCurrentPosition();
    if(!flush && player.isPlaying() && progressAfterRecovery>=0
        && position-progressAfterRecovery>=STABLE_PROGRESS_MS){
      retries=0;reopenedPausedLease=false;pausedLeaseMayExpire=false;progressAfterRecovery=-1;
    }
    // An idle television must never make an unchanged bookmark look more recent.
    if (position < 0 || position == lastSavedPosition) return;
    lastSavedPosition = position;
    history.save(account, contentId, position, player.getDuration(), flush);
  }

  void saveNow() {
    save(true);
    checkpointSaved.run();
  }

  long lifecyclePosition() {
    if (completed) return 0;
    if (reachedReady) return Math.max(0, player.getCurrentPosition());
    return Math.max(0, requestedStartPosition);
  }

  void close() {
    if (closed) return;
    saveNow();
    closed = true;
    cancelRecovery();
    handler.removeCallbacks(checkpoint);
    player.removeListener(this);
  }
}
