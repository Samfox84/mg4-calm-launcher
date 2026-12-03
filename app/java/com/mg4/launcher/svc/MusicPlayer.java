package com.mg4.launcher.svc;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

/**
 * Calm Launcher: lettore diretto per i brani del server Subsonic/Navidrome.
 *
 * Trasmette direttamente dall'URL del server (nessuna dipendenza da Ultrasonic). Pubblica una MediaSession cosi' che
 * l'auto mostri titolo/artista e i tasti al volante (play/pausa/avanti/indietro) funzionino.
 */
public final class MusicPlayer {

    public interface Listener {
        void onChanged(Subsonic.Song current, boolean playing);
    }

    /** calm.150: quando la coda finisce, fornisce i brani del prossimo album/elenco da far partire in automatico. */
    public interface Continuation {
        java.util.List<Subsonic.Song> next(Subsonic.Song lastPlayed);
    }

    private final Context app;
    private final Subsonic server;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final AudioManager am;
    private final MusicCache cache;

    private MediaPlayer mp;
    private MediaSession session;
    private final List<Subsonic.Song> queue = new ArrayList<>();
    private int index = -1;
    private int errorStreak = 0;   // errori di riproduzione consecutivi (azzerato al primo brano che parte)
    private boolean playing, prepared;
    private boolean currentIsStream;        // calm.122: il brano in corso è in streaming diretto (non da file locale)?
    private String fallbackTriedId;         // calm.122: id del brano per cui ho già provato il ripiego scarica-e-riproduci
    private Listener listener;
    private Continuation continuation;      // calm.150: seguito automatico a fine album/elenco
    private boolean continuous = true;      // calm.150: riproduzione continua (passa al prossimo) — attiva di default

    private final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) {
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause();
            else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) { if (mp != null) mp.setVolume(0.3f, 0.3f); }
            else if (change == AudioManager.AUDIOFOCUS_GAIN) { if (mp != null) mp.setVolume(1f, 1f); }
        }
    };

    public MusicPlayer(Context c, Subsonic server) {
        this.app = c.getApplicationContext();
        this.server = server;
        this.am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        this.cache = new MusicCache(app);
    }

    public void setListener(Listener l) { this.listener = l; }
    public void setContinuation(Continuation c) { this.continuation = c; }           // calm.150
    public void setContinuous(boolean on) { this.continuous = on; }                   // calm.150

    public Subsonic.Song current() { return (index >= 0 && index < queue.size()) ? queue.get(index) : null; }
    public boolean isPlaying() { return playing; }
    public int queueIndex() { return index; }                                        // calm.150: per "Prossimi"

    /** calm.150: i prossimi n brani in coda (per il riquadro "Prossimi"). */
    public java.util.List<Subsonic.Song> upcoming(int n) {
        java.util.List<Subsonic.Song> out = new ArrayList<>();
        for (int i = index + 1; i < queue.size() && out.size() < n; i++) out.add(queue.get(i));
        return out;
    }

    /** calm.150: salta direttamente a un brano della coda (da un tocco su "Prossimi"). */
    public void playAt(int absoluteIndex) {
        if (absoluteIndex >= 0 && absoluteIndex < queue.size()) { index = absoluteIndex; startCurrent(); }
    }

    private void ensureSession() {
        if (session != null) return;
        try {
            session = new MediaSession(app, "CalmMusic");
            session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            session.setCallback(new MediaSession.Callback() {
                @Override public void onPlay() { resume(); }
                @Override public void onPause() { pause(); }
                @Override public void onSkipToNext() { next(); }
                @Override public void onSkipToPrevious() { prev(); }
                @Override public void onStop() { stop(); }
            });
            session.setActive(true);
        } catch (Exception e) { Diag.put("musica.player", "sessione: " + e.getMessage()); }
    }

    /** Imposta la coda e parte dal brano scelto. */
    public void play(List<Subsonic.Song> list, int startAt) {
        queue.clear();
        queue.addAll(list);
        index = Math.max(0, Math.min(startAt, queue.size() - 1));
        startCurrent();
    }

    private void startCurrent() {
        Subsonic.Song s = current();
        if (s == null) return;
        ensureSession();
        if (am != null) {
            try {
                am.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            } catch (Exception ignored) {}
        }
        if (s.localPath != null && !s.localPath.isEmpty()) {   // calm.149: file locale da chiavetta USB → riproduci diretto, niente cache/server
            buildPlayer(s.localPath, false, s);
            Diag.put("musica.player", "USB locale: " + s.title);
            return;
        }
        java.io.File local = cache.cached(s.id);
        if (local != null) {
            buildPlayer(local.getAbsolutePath(), false, s);
            Diag.put("musica.player", "da cache: " + s.title);
        } else {
            String streamUrl = server.streamUrl(s.id);
            buildPlayer(streamUrl, true, s);
            // calm.122: log dell'URL (solo host+path, senza credenziali) per capire se lo stream fallisce
            String safe = streamUrl.replaceAll("[?&](t|s|p|u)=[^&]*", "&·");
            Diag.put("musica.player", "streaming: " + s.title + " · " + safe);
            cache.fetch(s.id, streamUrl);   // scarica in background per la prossima volta
        }
    }

    /** Crea il MediaPlayer sulla sorgente indicata (file locale o URL) e avvia la preparazione asincrona. */
    private void buildPlayer(String dataSource, boolean isStream, Subsonic.Song s) {
        releasePlayer();
        currentIsStream = isStream;
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            prepared = false;
            mp.setDataSource(dataSource);
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer m) { prepared = true; errorStreak = 0; m.start(); setPlaying(true); }
            });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer m) { ui.post(() -> next()); }   // fuori dal callback: evita il reset del player dentro il suo stesso onCompletion
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer m, int what, int extra) { onPlayError(what, extra); return true; }
            });
            mp.prepareAsync();
            pushMetadata(s);
            Diag.put("musica.player", "avvio: " + s.title + " - " + s.artist);
        } catch (Exception e) {
            Diag.put("musica.player", "setDataSource fallito: " + e.getMessage());
            onPlayError(-1, 0);
        }
    }

    /** calm.122: gestione errori di riproduzione. Se lo streaming DIRETTO fallisce, prima di arrendersi scarico il
     *  brano con la via della cache (HttpURLConnection, che funziona) e lo riproduco dal file locale. Solo se anche
     *  questo non va, salto al brano successivo. */
    private void onPlayError(int what, int extra) {
        Diag.put("musica.player", "errore riproduzione what=" + what + " extra=" + extra);
        final Subsonic.Song s = current();
        if (s != null && currentIsStream && !s.id.equals(fallbackTriedId)) {
            fallbackTriedId = s.id;
            Diag.put("musica.player", "streaming fallito → scarico e riproduco dal file…");
            final String id = s.id;
            final String url = server.streamUrl(id);
            new Thread(new Runnable() {
                @Override public void run() {
                    final java.io.File f = cache.fetchBlocking(id, url);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            Subsonic.Song now = current();
                            if (f != null && now != null && id.equals(now.id)) {
                                buildPlayer(f.getAbsolutePath(), false, now);
                                Diag.put("musica.player", "ripiego: riproduco dal file scaricato");
                            } else {
                                skipOnError();
                            }
                        }
                    });
                }
            }, "music-fallback").start();
            return;
        }
        skipOnError();
    }

    /** Salta al brano successivo dopo un errore, con un tetto per non ciclare se la rete è giù. */
    private void skipOnError() {
        if (!queue.isEmpty() && ++errorStreak <= Math.min(queue.size(), 5)) {
            ui.postDelayed(() -> next(), 1200);
        } else {
            Diag.put("musica.player", "troppi errori di fila (" + errorStreak + "): fermo");
        }
    }

    public void resume() {
        if (mp != null && prepared) { mp.start(); setPlaying(true); }
        else if (current() != null) startCurrent();
    }

    public void pause() {
        if (mp != null && prepared && mp.isPlaying()) { mp.pause(); setPlaying(false); }
    }

    public void toggle() { if (playing) pause(); else resume(); }

    public void next() {
        if (queue.isEmpty()) return;
        if (index >= queue.size() - 1) {
            // calm.154: fine della coda. Con riproduzione continua carico il prossimo album/elenco.
            // IMPORTANTE (correzione blocco schermo): continuation.next() può fare RETE (Subsonic) o I/O (USB).
            // Prima girava sul thread UI (next() arriva da onCompletion via ui.post) → la chiamata di rete sul
            // 4G dell'auto bloccava l'interfaccia: lo schermo si impuntava e si bloccava (ANR). Ora la faccio
            // in un thread di sfondo e torno sull'UI solo per cambiare coda e far partire il brano.
            if (continuous && continuation != null) {
                final Continuation cont = continuation;
                final Subsonic.Song last = queue.get(queue.size() - 1);
                new Thread(new Runnable() {
                    @Override public void run() {
                        List<Subsonic.Song> more = null;
                        try { more = cont.next(last); }
                        catch (Exception e) { Diag.put("musica.player", "continua: errore " + e); }
                        final List<Subsonic.Song> result = more;
                        ui.post(new Runnable() {
                            @Override public void run() {
                                if (result != null && !result.isEmpty()) {
                                    queue.clear(); queue.addAll(result); index = 0;
                                    Diag.put("musica.player", "continua: nuovo album/elenco (" + queue.size() + " brani)");
                                } else {
                                    index = 0;   // niente seguito: riparte dall'inizio della coda attuale
                                    Diag.put("musica.player", "continua: nessun seguito, riparto dalla coda");
                                }
                                startCurrent();
                            }
                        });
                    }
                }, "mg4-continua").start();
                return;   // l'avanzamento avviene nel post UI qui sopra, fuori dal thread
            }
            index = 0;   // continua disattivata: riparte dall'inizio, come prima
        } else {
            index++;
        }
        Diag.put("musica.player", "avanti: brano " + (index + 1) + "/" + queue.size());
        startCurrent();
    }

    public void prev() {
        if (queue.isEmpty()) return;
        // se oltre 3s, ricomincia il brano
        if (mp != null && prepared && mp.getCurrentPosition() > 3000) { mp.seekTo(0); return; }
        index = (index - 1 + queue.size()) % queue.size();
        startCurrent();
    }

    public void stop() {
        releasePlayer();
        setPlaying(false);
        if (am != null) try { am.abandonAudioFocus(focus); } catch (Exception ignored) {}
        if (session != null) { try { session.setActive(false); session.release(); } catch (Exception ignored) {} session = null; }
    }

    private void releasePlayer() {
        if (mp != null) {
            try { mp.reset(); mp.release(); } catch (Exception ignored) {}
            mp = null;
        }
        prepared = false;
    }

    private void setPlaying(boolean p) {
        playing = p;
        pushState();
        final Subsonic.Song s = current();
        ui.post(new Runnable() { @Override public void run() { if (listener != null) listener.onChanged(s, playing); } });
    }

    private void pushMetadata(Subsonic.Song s) {
        if (session == null) return;
        try {
            session.setMetadata(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, s.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, s.artist)
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, s.album)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, s.duration * 1000L).build());
        } catch (Exception ignored) {}
    }

    private void pushState() {
        if (session == null) return;
        try {
            long pos = (mp != null && prepared) ? mp.getCurrentPosition() : 0;
            session.setPlaybackState(new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                            | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                            | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_STOP)
                    .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, pos, 1f)
                    .build());
        } catch (Exception ignored) {}
    }
}
