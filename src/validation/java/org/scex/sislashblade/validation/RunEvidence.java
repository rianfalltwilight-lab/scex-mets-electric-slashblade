package org.scex.sislashblade.validation;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

/** 仅测试模组使用；开始和结束都核验同一运行清单，不接受历史通过结果。 */
public final class RunEvidence {
    private final Path path;
    private final JsonObject manifest;
    private final String digest;
    private RunEvidence(Path directory,String mode) throws Exception {
        path=directory.resolve("validation-inputs.json");
        digest=sha(path);manifest=JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        if(manifest.get("schema_version").getAsInt()!=1 || !manifest.get("mode").getAsString().equals(mode))
            throw new IllegalStateException("测试清单模式不符："+mode);
        java.util.UUID.fromString(manifest.get("run_id").getAsString());
        verify();
    }
    public static RunEvidence begin(Path directory,String mode) {
        try {return new RunEvidence(directory,mode);}
        catch(Exception failure) {throw new IllegalStateException("测试运行身份初始化失败",failure);}
    }
    private static String sha(Path file) throws Exception {
        var hash=MessageDigest.getInstance("SHA-256");
        try(var input=Files.newInputStream(file)) {byte[] bytes=new byte[65536];int count;while((count=input.read(bytes))>=0)hash.update(bytes,0,count);}
        return HexFormat.of().formatHex(hash.digest());
    }
    private void verify() throws Exception {
        if(!digest.equals(sha(path)))throw new IllegalStateException("运行期间清单已改变");
        for(var row:manifest.getAsJsonArray("inputs")) {
            var input=row.getAsJsonObject();var file=Path.of(input.get("path").getAsString());
            if(!sha(file).equals(input.get("sha256").getAsString()))throw new IllegalStateException("运行输入已改变："+file);
        }
    }
    public void finish(Map<String,Object> result) {
        result.put("run_id",manifest.get("run_id").getAsString());
        result.put("validation_mode",manifest.get("mode").getAsString());
        result.put("validation_inputs_sha256",digest);
        result.put("validation_fingerprints",new Gson().fromJson(manifest.getAsJsonObject("fingerprints"),Map.class));
        result.put("validation_execution",manifest.getAsJsonObject("execution_context").get("execution").getAsString());
        result.put("validation_java",System.getProperty("java.version"));
        result.put("validation_class_sources",Map.of("main",String.valueOf(org.scex.sislashblade.ElectricBladeItem.class.getProtectionDomain().getCodeSource()),
            "harness",String.valueOf(RunEvidence.class.getProtectionDomain().getCodeSource())));
        try {verify();}
        catch(Exception failure) {result.put("success",false);result.put("validation_failure",failure.toString());failure.printStackTrace();}
    }
}
