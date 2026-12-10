package com.bankpricemovement;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Function;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * A wiki that answers from a function and records every URL it was asked: no socket is opened. Answers arrive at once, or -
 * with {@link #deferred} - when the test calls {@link #flush}, which is how a row is looked at while its prices are on their way.
 */
final class FakeWiki
{
	final List<String> urls = new ArrayList<>();
	final Deque<Runnable> pending = new ArrayDeque<>();
	boolean deferred;
	/** The body for a URL, or null for an HTTP 500. */
	Function<String, String> body = url -> series(1_700_000_000L, 30, 100L);

	OkHttpClient client()
	{
		final OkHttpClient http = mock(OkHttpClient.class);
		when(http.newCall(any(Request.class))).thenAnswer(invocation ->
		{
			final Request request = invocation.getArgument(0);
			final String url = request.url().toString();
			urls.add(url);
			final Call call = mock(Call.class);
			doAnswer(enqueued ->
			{
				final Callback callback = enqueued.getArgument(0);
				final Runnable answer = () ->
				{
					final String text = body.apply(url);
					try
					{
						callback.onResponse(call, new Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
							.code(text == null ? 500 : 200).message("x")
							.body(ResponseBody.create(MediaType.parse("application/json"), text == null ? "" : text)).build());
					}
					catch (java.io.IOException e)
					{
						throw new IllegalStateException(e);
					}
				};
				if (deferred)
				{
					pending.add(answer);
				}
				else
				{
					answer.run();
				}
				return null;
			}).when(call).enqueue(any(Callback.class));
			return call;
		});
		return http;
	}

	void flush()
	{
		while (!pending.isEmpty())
		{
			pending.poll().run();
		}
	}

	/** {@code count} hourly points from {@code start}, the price {@code first}, {@code first + 10}, ... (both sides equal). */
	static String series(long start, int count, long first)
	{
		final StringBuilder sb = new StringBuilder("{\"data\":[");
		for (int i = 0; i < count; i++)
		{
			sb.append(i == 0 ? "" : ",").append("{\"timestamp\":").append(start + i * 3600L).append(",\"avgHighPrice\":")
				.append(first + i * 10L).append(",\"avgLowPrice\":").append(first + i * 10L).append('}');
		}
		return sb.append("]}").toString();
	}
}
