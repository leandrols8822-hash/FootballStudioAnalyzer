const API_BASE = "https://api.lynxmetrics.com/v1/football-studio";

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store"
    }
  });
}

function authorized(request, env) {
  const expected = env.APP_ACCESS_TOKEN;
  if (!expected) return false;
  return request.headers.get("authorization") === `Bearer ${expected}`;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method !== "GET") {
      return json({ error: "method_not_allowed" }, 405);
    }

    if (url.pathname === "/health") {
      return json({ status: "ok", service: "football-studio-proxy" });
    }

    if (url.pathname !== "/api/latest" && url.pathname !== "/api/results") {
      return json({ error: "not_found" }, 404);
    }

    if (!authorized(request, env)) {
      return json({ error: "unauthorized" }, 401);
    }

    if (!env.LYNXMETRICS_API_KEY) {
      return json({ error: "upstream_not_configured" }, 503);
    }

    const upstreamUrl = new URL(API_BASE + url.pathname.replace("/api", ""));
    if (url.pathname === "/api/results") {
      const requested = Number(url.searchParams.get("limit") || "100");
      const limit = Number.isFinite(requested)
        ? Math.min(100, Math.max(1, Math.floor(requested)))
        : 100;
      upstreamUrl.searchParams.set("limit", String(limit));
    }

    try {
      const upstream = await fetch(upstreamUrl.toString(), {
        headers: {
          "x-api-key": env.LYNXMETRICS_API_KEY,
          "accept": "application/json"
        }
      });

      const body = await upstream.text();
      if (!upstream.ok) {
        return json({
          error: "upstream_error",
          upstream_status: upstream.status
        }, 502);
      }

      let data;
      try {
        data = JSON.parse(body);
      } catch {
        return json({ error: "invalid_upstream_response" }, 502);
      }

      return json(data);
    } catch {
      return json({ error: "upstream_unavailable" }, 502);
    }
  }
};
