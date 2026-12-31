package com.physiomotionplus.physiomotionplusadminapi.care;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.ListenerRegistration;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
class ConversationEvents {
  private final CareService care;
  private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();

  ConversationEvents(CareService care) {
    this.care = care;
  }

  SseEmitter open(CareService.Actor actor, String threadId) throws Exception {
    var thread = care.messageThread(actor, threadId);
    var connection = care.connections().document(thread.getString("connectionId"));
    var stream = new Stream();
    stream.start(thread.getReference(), connection, actor);
    return stream.emitter;
  }

  SseEmitter openInbox(CareService.Actor actor) throws Exception {
    var updates = care.inboxChanges(actor);
    var stream = new Stream();
    stream.start(() -> stream.updatesListener = updates.addSnapshotListener((snapshot, error) -> {
      if (error != null) {
        stream.finish();
      } else {
        Long version = snapshot == null ? null : snapshot.getLong("version");
        stream.update(version == null ? 0 : version);
      }
    }));
    return stream.emitter;
  }

  @PreDestroy
  void stopTimer() {
    timer.shutdownNow();
  }

  private final class Stream {
    private final SseEmitter emitter = new SseEmitter(45_000L);
    private ListenerRegistration connectionListener;
    private ListenerRegistration updatesListener;
    private ScheduledFuture<?> heartbeat;
    private long sequence = -1;
    private boolean closed;

    void start(DocumentReference thread, DocumentReference connection, CareService.Actor actor) {
      start(() -> {
        connectionListener = connection.addSnapshotListener((snapshot, error) -> {
          if (error != null) {
            finish();
          } else if (snapshot == null || !snapshot.exists()
              || !"active".equals(snapshot.getString("status"))
              || !actor.uid().equals(snapshot.getString(actor.field()))) {
            revoke();
          }
        });
        updatesListener = thread.addSnapshotListener((snapshot, error) -> {
          if (error != null) {
            finish();
          } else if (snapshot == null || !snapshot.exists()
              || !actor.uid().equals(snapshot.getString(actor.field()))
              || !connection.getId().equals(snapshot.getString("connectionId"))) {
            revoke();
          } else {
            Long next = snapshot.getLong("sequence");
            update(next == null ? 0 : next);
          }
        });
      });
    }

    private synchronized void start(Runnable subscribe) {
      emitter.onCompletion(this::close);
      emitter.onError(ignored -> close());
      emitter.onTimeout(this::finish);
      try {
        subscribe.run();
        heartbeat = timer.scheduleAtFixedRate(
            () -> emit(SseEmitter.event().comment("keepalive")), 10, 10, TimeUnit.SECONDS);
      } catch (RuntimeException error) {
        close();
        throw error;
      }
    }

    private synchronized void update(long next) {
      if (next <= sequence) return;
      sequence = next;
      emit(SseEmitter.event().data(Long.toString(next)));
    }

    private synchronized void revoke() {
      emit(SseEmitter.event().data("closed"));
      finish();
    }

    private synchronized void emit(SseEmitter.SseEventBuilder event) {
      if (closed) return;
      try {
        emitter.send(event);
      } catch (IOException | IllegalStateException disconnected) {
        close();
      }
    }

    private synchronized void finish() {
      if (closed) return;
      close();
      emitter.complete();
    }

    private synchronized void close() {
      if (closed) return;
      closed = true;
      if (updatesListener != null) updatesListener.remove();
      if (connectionListener != null) connectionListener.remove();
      if (heartbeat != null) heartbeat.cancel(false);
    }
  }
}
