package com.nexora.ai.model;

public class SearchResult {
    public String title;
    public String url;
    public String snippet;

    public SearchResult(String title, String url, String snippet) {
        this.title = title;
        this.url = url;
        this.snippet = snippet;
    }
}
