(function () {
    function escapeHtml(str) {
        return str.replace(/&/g, "&amp;")
                  .replace(/</g, "&lt;")
                  .replace(/>/g, "&gt;")
                  .replace(/"/g, "&quot;");
    }

    function highlightCode(code) {
        var escaped = escapeHtml(code);
        escaped = escaped.replace(/(\/\/.*$|#.*$)/gm, '<span class="cmt">$1</span>');
        escaped = escaped.replace(/(".*?"|'.*?')/g, '<span class="str">$1</span>');
        escaped = escaped.replace(/\b(public|private|protected|class|interface|void|int|boolean|String|return|if|else|for|while|new|final|static|import|package|function|const|let|var|def|async|await|try|catch)\b/g, '<span class="kw">$1</span>');
        return escaped;
    }

    function renderMarkdown(md) {
        var codeBlocks = [];
        md = md.replace(/```([a-zA-Z0-9_+-]*)\n([\s\S]*?)```/g, function (_, lang, code) {
            var idx = codeBlocks.length;
            var label = lang ? lang.toUpperCase() : "CODE";
            var block = '<div class="code-block">' +
                '<div class="code-header"><span>' + escapeHtml(label) + '</span>' +
                '<button class="copy-btn" onclick="window.copyCode(' + idx + ')">Salin</button></div>' +
                '<pre><code>' + highlightCode(code) + '</code></pre></div>';
            codeBlocks.push({ html: block, raw: code });
            return "@@CODEBLOCK_" + idx + "@@";
        });

        var html = escapeHtml(md);
        html = html.replace(/^### (.*)$/gm, "<h3>$1</h3>");
        html = html.replace(/^## (.*)$/gm, "<h2>$1</h2>");
        html = html.replace(/^# (.*)$/gm, "<h1>$1</h1>");
        html = html.replace(/^&gt; (.*)$/gm, "<blockquote>$1</blockquote>");
        html = html.replace(/\*\*(.*?)\*\*/g, "<strong>$1</strong>");
        html = html.replace(/\*(.*?)\*/g, "<em>$1</em>");
        html = html.replace(/`([^`]+)`/g, "<code>$1</code>");
        html = html.replace(/\[([^\]]+)\]\((https?:\/\/[^)]+)\)/g, '<a href="$2">$1</a>');
        html = html.replace(/^- (.*)$/gm, "<li>$1</li>");
        html = html.replace(/(<li>.*<\/li>)/gs, "<ul>$1</ul>");
        html = html.replace(/\n\n+/g, "</p><p>");
        html = "<p>" + html.replace(/\n/g, "<br>") + "</p>";

        window._nexoraCodeBlocks = codeBlocks;
        html = html.replace(/@@CODEBLOCK_(\d+)@@/g, function (_, idx) {
            return codeBlocks[Number(idx)].html;
        });
        return html;
    }

    window.copyCode = function (idx) {
        if (window._nexoraCodeBlocks && window._nexoraCodeBlocks[idx]) {
            var raw = window._nexoraCodeBlocks[idx].raw;
            if (window.NexoraBridge && typeof window.NexoraBridge.copyText === "function") {
                window.NexoraBridge.copyText(raw);
            }
        }
    };

    window.renderNexoraContent = function (markdownText) {
        var container = document.getElementById("content");
        if (container) {
            container.innerHTML = renderMarkdown(markdownText || "");
        }
    };
})();
