package ch.james.runner;

import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URI;
import java.time.Instant;
import java.util.HashSet;

/** Strict, bounded, data-only protocol. Remote callers cannot supply scripts or actions. */
final class RunnerOrder {
    static final class Product {
        final String sku, name, pack, url;
        final int quantity;
        Product(String sku, String name, String pack, int quantity, String url) {
            this.sku = sku; this.name = name; this.pack = pack; this.quantity = quantity; this.url = url;
        }
        boolean same(Product p) {
            return sku.equals(p.sku) && name.equals(p.name) && pack.equals(p.pack)
                && url.equals(p.url) && quantity == p.quantity;
        }
    }
    final String id, expires;
    final Product[] products;
    RunnerOrder(String id, String expires, Product[] products) {
        this.id=id; this.expires=expires; this.products=products;
    }
    static RunnerOrder parse(JSONObject json) throws Exception {
        if (json.length()!=5 || !Integer.valueOf(1).equals(json.get("protocol")) || !"coop".equals(json.get("shop")))
            throw new IllegalArgumentException("INVALID_JOB");
        String id=strictString(json,"id"), expires=strictString(json,"expires_at");
        if (!id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
            || !Instant.parse(expires).isAfter(Instant.now())) throw new IllegalArgumentException("INVALID_JOB");
        JSONArray list=json.getJSONArray("targets");
        if (list.length()<1 || list.length()>RunnerPlan.MAX_PRODUCTS) throw new IllegalArgumentException("INVALID_JOB");
        Product[] products=new Product[list.length()];
        HashSet<String> seen=new HashSet<>();
        int total=0;
        for (int i=0;i<products.length;i++) {
            JSONObject t=list.getJSONObject(i);
            if (t.length()!=5) throw new IllegalArgumentException("INVALID_JOB");
            String sku=strictString(t,"sku"), name=strictString(t,"name"), pack=strictString(t,"pack"), url=strictString(t,"url");
            Object raw=t.get("quantity");
            if (!(raw instanceof Integer))
                throw new IllegalArgumentException("INVALID_JOB");
            int q=((Number)raw).intValue();
            URI u=new URI(url);
            if (!sku.matches("[0-9]{7}") || !seen.add(sku) || name.length()<1 || name.length()>160
                || !name.equals(name.trim()) || name.codePoints().anyMatch(c->c<32)
                || !pack.matches("[1-9][0-9]{0,4} (g|kg|l|ml|cl)") || q<1 || q>RunnerPlan.MAX_PER_PRODUCT
                || url.length()>500 || !"https".equals(u.getScheme()) || !"www.coop.ch".equals(u.getHost())
                || u.getPort()!=-1 || u.getUserInfo()!=null || u.getQuery()!=null || u.getFragment()!=null
                || !u.getRawPath().matches("/de/.+/p/"+sku+"/?")) throw new IllegalArgumentException("INVALID_JOB");
            products[i]=new Product(sku,name,pack,q,url);
            total+=q;
        }
        if (total>RunnerPlan.MAX_TOTAL) throw new IllegalArgumentException("INVALID_JOB");
        return new RunnerOrder(id,expires,products);
    }
    private static String strictString(JSONObject json, String key) throws Exception {
        Object v=json.get(key);
        if (!(v instanceof String)) throw new IllegalArgumentException("INVALID_JOB");
        return (String)v;
    }
    boolean same(RunnerOrder o) {
        if (!id.equals(o.id) || !expires.equals(o.expires) || products.length!=o.products.length) return false;
        for (int i=0;i<products.length;i++) if (!products[i].same(o.products[i])) return false;
        return true;
    }
    static JSONObject receipt(Product[] products, boolean ok, int attempts, String code) throws Exception {
        JSONArray counts=new JSONArray();
        if (ok) for (Product p:products) counts.put(new JSONObject().put("sku",p.sku).put("quantity",p.quantity));
        return new JSONObject().put("protocol",1).put("status",ok?"verified":"stopped")
            .put("attempts",attempts).put("code",code).put("quantities",counts);
    }
}
