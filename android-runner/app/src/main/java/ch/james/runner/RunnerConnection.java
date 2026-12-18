package ch.james.runner;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Native, narrow authenticated HTTPS client. Never shares credentials with a WebView. */
final class RunnerConnection {
    private static final String KEY="james-runner-device-v1";
    private static final String PREFIX="/api/runner/v1";
    final String origin;
    private final String token;
    RunnerConnection(String origin, String token) throws Exception {
        URI u=new URI(origin.trim());
        if (!"https".equals(u.getScheme()) || u.getHost()==null ||
            u.getUserInfo()!=null || u.getQuery()!=null || u.getFragment()!=null ||
            (u.getPort()!=-1 && u.getPort()!=443) ||
            !(u.getPath().isEmpty() || "/".equals(u.getPath())) ||
            !token.matches("jr1_[A-Za-z0-9_-]{43}")) throw new IllegalArgumentException("INVALID_CONNECTION");
        this.origin="https://"+u.getRawAuthority(); this.token=token;
    }
    private static SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if (!ks.containsAlias(KEY)) {
            KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
            gen.generateKey();
        }
        return (SecretKey)ks.getKey(KEY,null);
    }
    void save(SharedPreferences prefs) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        c.updateAAD(origin.getBytes(StandardCharsets.UTF_8));
        byte[] ciphertext=c.doFinal(token.getBytes(StandardCharsets.US_ASCII));
        if (!prefs.edit().putString("api_origin",origin)
            .putString("api_iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP))
            .putString("api_token",Base64.encodeToString(ciphertext,Base64.NO_WRAP)).commit())
            throw new IllegalStateException("CONNECTION_SAVE_FAILED");
    }
    static RunnerConnection load(SharedPreferences prefs) throws Exception {
        String origin=prefs.getString("api_origin","");
        if (origin.isEmpty()) return null;
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(prefs.getString("api_iv",""),Base64.NO_WRAP)));
        c.updateAAD(origin.getBytes(StandardCharsets.UTF_8));
        String token=new String(c.doFinal(Base64.decode(prefs.getString("api_token",""),Base64.NO_WRAP)),StandardCharsets.US_ASCII);
        return new RunnerConnection(origin,token);
    }
    JSONObject device() throws Exception { return request("/device",null); }
    JSONObject next() throws Exception { return request("/next",null); }
    JSONObject claim(String id) throws Exception { return request("/jobs/"+jobId(id)+"/claim",new JSONObject().put("protocol",1)); }
    JSONObject result(String id,JSONObject result) throws Exception { return request("/jobs/"+jobId(id)+"/result",result); }
    private static String jobId(String id) {
        if (!id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) throw new IllegalArgumentException("INVALID_JOB_ID");
        return id;
    }
    private JSONObject request(String path, JSONObject body) throws Exception {
        HttpsURLConnection c=(HttpsURLConnection)new URI(origin+PREFIX+path).toURL().openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(8000);c.setReadTimeout(8000);c.setUseCaches(false);
            c.setRequestProperty("Authorization","Bearer "+token);
            c.setRequestProperty("X-James-Runner-Capability","expanded-cart-v1");
            c.setRequestProperty("Accept","application/json");c.setRequestProperty("Cache-Control","no-store");
            if (body!=null) {
                byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);
                c.setRequestMethod("POST");c.setDoOutput(true);c.setFixedLengthStreamingMode(bytes.length);
                c.setRequestProperty("Content-Type","application/json");
                try (java.io.OutputStream out=c.getOutputStream()) {out.write(bytes);}
            } else c.setRequestMethod("GET");
            int status=c.getResponseCode();
            if (status!=200) throw new IllegalStateException("API_HTTP_"+status);
            String type=c.getContentType();
            if (type==null || !type.toLowerCase(java.util.Locale.ROOT).startsWith("application/json"))
                throw new IllegalStateException("API_RESPONSE_INVALID");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[2048];
                for(int n;(n=in.read(b))!=-1;){
                    if(out.size()+n>32768) throw new IllegalStateException("API_RESPONSE_TOO_LARGE");
                    out.write(b,0,n);
                }
                return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }
        } finally {c.disconnect();}
    }
}
