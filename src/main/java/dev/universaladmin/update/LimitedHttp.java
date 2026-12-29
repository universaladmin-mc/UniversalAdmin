package dev.universaladmin.update;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Every request about updates goes through here, because the JDK's own
 * timeout only covers the headers of an answer: a server that falls silent in
 * the middle of a file would be waited for until the restart, and so would
 * everybody who wants to update something in the meantime.
 */
final class LimitedHttp implements AutoCloseable {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final int MEGABYTE = 1024 * 1024;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /**
     * @param limit         until the last byte is there
     * @param mostMegabytes what is larger is given up
     */
    HttpResponse<byte[]> get(HttpRequest request, Duration limit, int mostMegabytes) throws IOException, InterruptedException {
        CompletableFuture<HttpResponse<byte[]>> answer = client.sendAsync(request, headers -> new Limited(mostMegabytes));
        try {
            return answer.get(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new HttpTimeoutException("no complete answer within " + limit.toSeconds() + " seconds");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            while (cause instanceof CompletionException && cause.getCause() != null) {
                cause = cause.getCause();
            }
            throw cause instanceof IOException known ? known : new IOException(cause);
        } finally {
            // Closes the connection if the answer is not complete.
            answer.cancel(true);
        }
    }

    @Override
    public void close() {
        client.shutdownNow();
    }

    /** Collects the bytes like the JDK's own, up to a limit. */
    private static final class Limited implements HttpResponse.BodySubscriber<byte[]> {

        private final HttpResponse.BodySubscriber<byte[]> all = HttpResponse.BodySubscribers.ofByteArray();
        private final int mostMegabytes;
        private Flow.Subscription subscription;
        private long received;

        Limited(int mostMegabytes) {
            this.mostMegabytes = mostMegabytes;
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return all.getBody();
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            all.onSubscribe(subscription);
        }

        @Override
        public void onNext(List<ByteBuffer> part) {
            received += part.stream().mapToLong(ByteBuffer::remaining).sum();
            if (received <= (long) mostMegabytes * MEGABYTE) {
                all.onNext(part);
                return;
            }
            subscription.cancel();
            all.onError(new UpdateException("the answer is larger than " + mostMegabytes + " MB, so it was given up",
                    UpdateProblem.Reason.TOO_LARGE, Integer.toString(mostMegabytes)));
        }

        @Override
        public void onError(Throwable error) {
            all.onError(error);
        }

        @Override
        public void onComplete() {
            all.onComplete();
        }
    }
}
