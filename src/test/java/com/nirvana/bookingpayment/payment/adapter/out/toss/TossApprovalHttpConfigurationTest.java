package com.nirvana.bookingpayment.payment.adapter.out.toss;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.apache.hc.core5.http.ConnectionRequestTimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpServer;

class TossApprovalHttpConfigurationTest {

	@Test
	void timesOutWhenTheApprovalPoolIsFullAndWhenTossDoesNotRespond() throws Exception {
		var received = new CountDownLatch(1);
		var releaseResponse = new CountDownLatch(1);
		var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/confirm", exchange -> {
			received.countDown();
			try {
				releaseResponse.await(5, TimeUnit.SECONDS);
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			} finally {
				exchange.close();
			}
		});
		var factory = new TossApprovalHttpConfiguration().tossApprovalRequestFactory(
			1, Duration.ofMillis(100), Duration.ofSeconds(1), Duration.ofSeconds(2));
		server.start();
		try (var executor = Executors.newSingleThreadExecutor()) {
			var client = RestClient.builder().requestFactory(factory)
				.baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build();
			var firstApproval = executor.submit(() -> client.post().uri("/confirm").retrieve().toBodilessEntity());
			assertThat(received.await(1, TimeUnit.SECONDS)).isTrue();

			assertThatThrownBy(() -> client.post().uri("/confirm").retrieve().toBodilessEntity())
				.isInstanceOf(ResourceAccessException.class)
				.hasRootCauseInstanceOf(ConnectionRequestTimeoutException.class);
			assertThatThrownBy(() -> firstApproval.get(4, TimeUnit.SECONDS))
				.hasCauseInstanceOf(ResourceAccessException.class)
				.hasRootCauseInstanceOf(SocketTimeoutException.class);
		} finally {
			releaseResponse.countDown();
			server.stop(0);
			factory.destroy();
		}
	}

	@Test
	void cancellationRequestsTimeOutWhenTossDoesNotRespond() throws Exception {
		var releaseResponse = new CountDownLatch(1);
		var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/cancel", exchange -> {
			try {
				releaseResponse.await(5, TimeUnit.SECONDS);
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			} finally {
				exchange.close();
			}
		});
		var factory = new TossApprovalHttpConfiguration().tossRequestFactory(Duration.ofSeconds(1),
			Duration.ofMillis(300));
		server.start();
		try {
			var client = RestClient.builder().requestFactory(factory)
				.baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build();
			long startedAt = System.nanoTime();
			assertThatThrownBy(() -> client.post().uri("/cancel").retrieve().toBodilessEntity())
				.isInstanceOf(ResourceAccessException.class)
				.hasRootCauseInstanceOf(SocketTimeoutException.class);
			assertThat(Duration.ofNanos(System.nanoTime() - startedAt)).isLessThan(Duration.ofSeconds(3));
		} finally {
			releaseResponse.countDown();
			server.stop(0);
		}
	}
}
