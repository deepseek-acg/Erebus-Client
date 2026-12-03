package dev.erebus.client.module.combat.crystal;
public final class SpotSearch {
    public SpotSearch(CrystalEngine engine) {}
    public SearchResult search(SearchContext ctx) { return new SearchResult(null, Reject.NO_TARGET, 0); }
    public Rating rate(Spot candidate, SearchContext ctx, boolean current) { return new Rating(null, Reject.NO_TARGET); }
}
