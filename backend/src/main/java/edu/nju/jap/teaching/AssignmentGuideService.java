package edu.nju.jap.teaching;

import edu.nju.jap.model.entity.GuideConfig;
import edu.nju.jap.model.entity.LabelDef;
import edu.nju.jap.service.ConfigService;
import edu.nju.jap.service.support.GuideAttachment;
import edu.nju.jap.service.support.GuideConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static edu.nju.jap.teaching.TeachingStore.*;

@Service
public class AssignmentGuideService {
    private static final Logger log = LoggerFactory.getLogger(AssignmentGuideService.class);
    private final GuideConfigLoader loader;
    private final ConfigService configs;
    private final Path archive;

    @Autowired
    public AssignmentGuideService(GuideConfigLoader loader, ConfigService configs) {
        this(loader, configs, Path.of("data", "guides", "assignments"));
    }

    AssignmentGuideService(GuideConfigLoader loader, ConfigService configs, Path archive) {
        this.loader = loader;
        this.configs = configs;
        this.archive = archive;
    }

    record Snapshot(GuideConfig config, String key) {}

    Snapshot snapshot(Object selected, String mode, List<Map<String,Object>> cases) {
        long id = selected == null ? 0 : num(selected);
        if (selected != null && (id < 1 || id > Integer.MAX_VALUE)) throw error(400, "指南编号无效");
        var config = selected == null ? loader.loadActive() : loader.load((int) id);
        var tags = Stream.concat(config.primaryTags.stream(), config.secondaryTags.stream())
                .map(LabelDef::shortName).collect(Collectors.toSet());
        var types = config.relationTypes.stream().map(LabelDef::shortName).collect(Collectors.toSet());
        for (var material : cases) {
            var standard = (Map<?,?>) material.get("standard");
            if ("LABEL".equals(mode) || "FULL_GRAPH".equals(mode)) {
                checkCodes(material, standard.get("propositions"), "tag", tags);
            }
            if ("RELATION".equals(mode) || "FULL_GRAPH".equals(mode)) {
                checkCodes(material, standard.get("relations"), "type", types);
            }
        }
        if (config.attachmentName == null || config.attachmentName.isBlank()) return new Snapshot(config, null);

        var source = configs.getAttachmentFile((int) config.id).toPath();
        String key = UUID.randomUUID().toString();
        var target = archive.resolve(key);
        try {
            Files.createDirectories(archive);
            Files.copy(source, target);
        } catch (IOException ex) {
            if (!(ex instanceof FileAlreadyExistsException)) cleanup(target);
            throw error(500, "无法保存指南附件，请重试");
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) cleanup(target);
                }
            });
        }
        return new Snapshot(config, key);
    }

    private void checkCodes(Map<String,Object> material, Object rows, String field, Set<String> codes) {
        for (var row : TeachingGrader.rows(rows)) {
            String code = str(row, field);
            if (!codes.contains(code)) throw error(400, "指南缺少《" + material.get("title")
                    + "》评分所需的" + ("tag".equals(field) ? "标签 " : "关系 ") + code + "，请选择其他版本");
        }
    }

    private void cleanup(Path file) {
        try { Files.deleteIfExists(file); }
        catch (IOException ex) { log.warn("指南附件清理失败 {}", file, ex); }
    }

    GuideAttachment attachment(Object key, Map<String,Object> config) {
        if (!(key instanceof String name) || !name.matches("[0-9a-f-]{36}")) throw error(404, "指南没有附件");
        return new GuideAttachment(archive.resolve(name), (String) config.get("attachmentName"));
    }
}
