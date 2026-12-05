package edu.nju.jap.teaching;

import javax.sql.DataSource;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.nju.jap.training.TrainingService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;
import java.util.*;

@Component @Order(20) @Profile("!test")
public class TeachingSchema implements ApplicationRunner {
    private final DataSource source;
    private final TrainingService training;
    private final ObjectMapper json;
    public TeachingSchema(DataSource source, TrainingService training, ObjectMapper json) {
        this.source=source; this.training=training; this.json=json;
    }
    @Override public void run(ApplicationArguments args) throws Exception {
        ResourceDatabasePopulator populator=new ResourceDatabasePopulator(new ClassPathResource("db/teaching.sql"));
        populator.setSqlScriptEncoding("UTF-8"); populator.execute(source);
        JdbcTemplate db=new JdbcTemplate(source);
        for (Map<String,Object> item:training.listCases(1)) {
            String code=String.valueOf(item.get("caseCode"));
            if (db.queryForObject("SELECT COUNT(*) FROM teaching_material WHERE seed_code=?",Integer.class,code)>0) continue;
            Map<String,Object> c=training.getCaseDetail(1,code,"XRAY");
            db.update("INSERT INTO teaching_material(owner_id,seed_code,title,case_no,body,tags_json,standard_json,published) VALUES(1,?,?,?,?,?,?,1)",
                code,c.get("title"),c.get("caseNo"),c.get("cleanText"),json.writeValueAsString(List.of(String.valueOf(c.getOrDefault("category","案例")))),
                json.writeValueAsString(Map.of("propositions",c.get("propositions"),"relations",c.get("relations"))));
        }
    }
}
