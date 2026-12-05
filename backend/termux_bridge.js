const http = require("http");
const { exec } = require("child_process");

const PORT = 8788;

const server = http.createServer((req, res) => {
  if (req.method !== "POST" || req.url !== "/exec") {
    res.writeHead(404, { "Content-Type": "application/json" });
    return res.end(JSON.stringify({ error: "Gunakan POST /exec" }));
  }
  let body = "";
  req.on("data", c => {
    body += c;
    if (body.length > 16384) req.destroy();
  });
  req.on("end", () => {
    try {
      const { cmd } = JSON.parse(body || "{}");
      if (!cmd || typeof cmd !== "string") {
        res.writeHead(400, { "Content-Type": "application/json" });
        return res.end(JSON.stringify({ output: "Perintah kosong" }));
      }
      exec(cmd, { timeout: 55000, maxBuffer: 512 * 1024 }, (err, stdout, stderr) => {
        const out = [stdout, stderr, err ? `Exit: ${err.code || err.message}` : ""]
          .filter(Boolean)
          .join("\n");
        res.writeHead(200, { "Content-Type": "application/json; charset=utf-8" });
        res.end(JSON.stringify({ output: out || "(selesai tanpa output)" }));
      });
    } catch (e) {
      res.writeHead(400, { "Content-Type": "application/json" });
      res.end(JSON.stringify({ output: "JSON tidak valid" }));
    }
  });
});

server.listen(PORT, "127.0.0.1", () => {
  console.log(`NEXORA Termux Bridge aktif di http://127.0.0.1:${PORT}`);
});
