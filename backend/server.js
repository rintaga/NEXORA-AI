const http = require("http");

const PORT = process.env.PORT || 8787;
const TAVILY_API_KEY = process.env.TAVILY_API_KEY || "";

function sendJson(res, status, data) {
  res.writeHead(status, { "Content-Type": "application/json; charset=utf-8" });
  res.end(JSON.stringify(data));
}

const server = http.createServer((req, res) => {
  if (req.method === "GET" && req.url === "/health") {
    return sendJson(res, 200, { status: "ok", service: "nexora-search-backend" });
  }

  if (req.method === "POST" && req.url === "/search") {
    let body = "";
    req.on("data", chunk => {
      body += chunk;
      if (body.length > 65536) req.destroy();
    });
    req.on("end", async () => {
      try {
        const payload = JSON.parse(body || "{}");
        const query = (payload.query || "").trim();
        const apiKey = payload.api_key || TAVILY_API_KEY;
        if (!query) return sendJson(res, 400, { error: "Query wajib diisi" });

        if (apiKey) {
          const resp = await fetch("https://api.tavily.com/search", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              api_key: apiKey,
              query,
              max_results: payload.max_results || 5
            })
          });
          const data = await resp.json();
          return sendJson(res, resp.status, data);
        }

        const ddgUrl = `https://api.duckduckgo.com/?q=${encodeURIComponent(query)}&format=json&no_html=1`;
        const ddgResp = await fetch(ddgUrl);
        const ddg = await ddgResp.json();
        const results = [];
        if (ddg.AbstractText) {
          results.push({ title: ddg.Heading || query, url: ddg.AbstractURL || "", content: ddg.AbstractText });
        }
        for (const t of (ddg.RelatedTopics || []).slice(0, 4)) {
          if (t && t.Text) {
            results.push({ title: "Referensi", url: t.FirstURL || "", content: t.Text });
          }
        }
        return sendJson(res, 200, { results });
      } catch (err) {
        return sendJson(res, 500, { error: err.message });
      }
    });
    return;
  }

  sendJson(res, 404, { error: "Endpoint tidak ditemukan" });
});

server.listen(PORT, () => {
  console.log(`NEXORA Search Backend berjalan di port ${PORT}`);
});
