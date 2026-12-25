CREATE TABLE IF NOT EXISTS teaching_class (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(128) NOT NULL,
 owner_id BIGINT NOT NULL, join_code VARCHAR(32) NOT NULL UNIQUE,
 archived INT NOT NULL DEFAULT 0, created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS teaching_member (
 class_id BIGINT NOT NULL, user_id BIGINT NOT NULL, PRIMARY KEY(class_id,user_id)
);
CREATE TABLE IF NOT EXISTS teaching_material (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, owner_id BIGINT NOT NULL, seed_code VARCHAR(32) UNIQUE,
 title VARCHAR(255) NOT NULL, case_no VARCHAR(128), body LONGTEXT NOT NULL,
 tags_json LONGTEXT NOT NULL, standard_json LONGTEXT NOT NULL,
 published INT NOT NULL DEFAULT 0, archived INT NOT NULL DEFAULT 0,
 revision INT NOT NULL DEFAULT 1, gold_task_id BIGINT NULL, gold_document_id BIGINT NULL,
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS teaching_assignment (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, owner_id BIGINT NOT NULL, class_id BIGINT NOT NULL,
 material_id BIGINT NOT NULL, title VARCHAR(255) NOT NULL, description LONGTEXT,
 mode VARCHAR(32) NOT NULL, deadline TIMESTAMP NULL, allow_retry INT NOT NULL,
 guide_version_id BIGINT NULL, guide_snapshot_json LONGTEXT NULL, guide_attachment_key VARCHAR(36) NULL,
 snapshot_json LONGTEXT NOT NULL, created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS teaching_assignment_case (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, assignment_id BIGINT NOT NULL, material_id BIGINT NOT NULL,
 sort_order INT NOT NULL DEFAULT 0, snapshot_json LONGTEXT NOT NULL,
 UNIQUE (assignment_id, material_id)
);
CREATE TABLE IF NOT EXISTS teaching_assignee (
 assignment_id BIGINT NOT NULL, user_id BIGINT NOT NULL, reminded INT NOT NULL DEFAULT 0,
 PRIMARY KEY(assignment_id,user_id)
);
CREATE TABLE IF NOT EXISTS teaching_draft (
 assignment_id BIGINT NOT NULL, user_id BIGINT NOT NULL, assignment_case_id BIGINT NOT NULL DEFAULT 0,
 answer_json LONGTEXT NOT NULL,
 updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(assignment_id,user_id,assignment_case_id)
);
CREATE TABLE IF NOT EXISTS teaching_submission (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, assignment_id BIGINT NOT NULL, assignment_case_id BIGINT NULL,
 user_id BIGINT NOT NULL,
 request_key VARCHAR(64) NOT NULL, version INT NOT NULL, answer_json LONGTEXT NOT NULL,
 report_json LONGTEXT NOT NULL, total_score INT NOT NULL, segment_score INT NOT NULL,
 label_score INT NOT NULL, relation_score INT NOT NULL, teacher_comment LONGTEXT,
 submitted_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(assignment_case_id,user_id,request_key), UNIQUE(assignment_case_id,user_id,version)
);
CREATE TABLE IF NOT EXISTS teaching_mistake (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, assignment_id BIGINT NOT NULL, assignment_case_id BIGINT NOT NULL DEFAULT 0,
 user_id BIGINT NOT NULL,
 question_key VARCHAR(96) NOT NULL, detail_json LONGTEXT NOT NULL,
 mastered INT NOT NULL DEFAULT 0, updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(assignment_id,assignment_case_id,user_id,question_key)
);
CREATE TABLE IF NOT EXISTS teaching_study (
 user_id BIGINT NOT NULL, material_id BIGINT NOT NULL,
 completed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(user_id,material_id)
);
CREATE TABLE IF NOT EXISTS teaching_mistake_review (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 user_id BIGINT NOT NULL,
 assignment_id BIGINT NOT NULL,
 assignment_case_id BIGINT NOT NULL DEFAULT 0,
 diagnostic_key VARCHAR(128) NOT NULL,
 topic VARCHAR(32) NOT NULL,
 submission_id BIGINT NOT NULL DEFAULT 0,
 attempt_count INT NOT NULL DEFAULT 0,
 pass_count INT NOT NULL DEFAULT 0,
 last_passed INT NOT NULL DEFAULT 0,
 last_reviewed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(user_id,assignment_id,assignment_case_id,diagnostic_key)
);

CREATE TABLE IF NOT EXISTS practice_attempt (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, material_id BIGINT NOT NULL,
 mode VARCHAR(32) NOT NULL, title VARCHAR(255) NOT NULL, version INT NOT NULL,
 body LONGTEXT NOT NULL, standard_json LONGTEXT NOT NULL, answer_json LONGTEXT NOT NULL,
 report_json LONGTEXT NOT NULL, total_score INT NOT NULL, label_score INT NOT NULL,
 relation_score INT NOT NULL, segment_score INT NOT NULL, submitted_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(user_id,material_id,mode,version)
);
CREATE TABLE IF NOT EXISTS practice_review (
 user_id BIGINT NOT NULL, origin VARCHAR(16) NOT NULL, attempt_id BIGINT NOT NULL,
 diagnostic_key VARCHAR(128) NOT NULL, topic VARCHAR(32) NOT NULL, attempt_count INT NOT NULL,
 pass_count INT NOT NULL, last_passed INT NOT NULL, last_reviewed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(user_id,origin,attempt_id,diagnostic_key)
);
