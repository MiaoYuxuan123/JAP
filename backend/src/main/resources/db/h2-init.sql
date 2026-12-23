CREATE TABLE IF NOT EXISTS mail_service_config (
    id BIGINT NOT NULL PRIMARY KEY,
    enabled BOOLEAN NOT NULL,
    product_name VARCHAR(128) NULL,
    public_base_url VARCHAR(2048) NULL,
    from_address VARCHAR(254) NULL,
    smtp_host VARCHAR(255) NULL,
    smtp_port INT NULL,
    smtp_username VARCHAR(254) NULL,
    smtp_auth BOOLEAN NOT NULL,
    security_mode VARCHAR(16) NULL,
    password_ciphertext TEXT NULL,
    revision BIGINT NOT NULL,
    updated_by BIGINT NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT chk_mail_service_config_singleton CHECK (id = 1)
);

CREATE TABLE IF NOT EXISTS sys_user (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(64) NOT NULL UNIQUE,
    email VARCHAR(254) NULL,
    password_hash VARCHAR(255) NOT NULL,
    real_name VARCHAR(64) NOT NULL,
    avatar TEXT NULL,
    role VARCHAR(32) NOT NULL,
    can_create_task INT NOT NULL DEFAULT 0,
    status INT NOT NULL DEFAULT 0,
    last_seen TIMESTAMP NULL,
    credential_version INT NOT NULL DEFAULT 0,
    is_deleted INT NOT NULL DEFAULT 0,
    CONSTRAINT uk_sys_user_email UNIQUE (email)
);

CREATE TABLE IF NOT EXISTS email_recovery_token (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    purpose VARCHAR(32) NOT NULL,
    email VARCHAR(254) NOT NULL,
    token_hash CHAR(64) NOT NULL,
    credential_version INT NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    consumed_at TIMESTAMP(6) NULL,
    CONSTRAINT uk_email_recovery_token_hash UNIQUE (token_hash)
);

CREATE TABLE IF NOT EXISTS auth_token (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    token VARCHAR(512) NOT NULL,
    expired_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS guide_version (
    id INT AUTO_INCREMENT PRIMARY KEY,
    version_name VARCHAR(128) NOT NULL,
    description VARCHAR(512),
    attachment_name VARCHAR(255) NULL,
    is_active BOOLEAN NOT NULL DEFAULT FALSE,
    created_by BIGINT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS label_l1 (
    id INT AUTO_INCREMENT PRIMARY KEY,
    guide_version_id INT NOT NULL,
    name VARCHAR(64) NOT NULL,
    abbr VARCHAR(16) NOT NULL,
    description VARCHAR(255)
);

CREATE TABLE IF NOT EXISTS label_l2 (
    id INT AUTO_INCREMENT PRIMARY KEY,
    guide_version_id INT NOT NULL,
    parent_l1_id INT NOT NULL,
    name VARCHAR(64) NOT NULL,
    abbr VARCHAR(32) NOT NULL,
    description VARCHAR(255)
);

CREATE TABLE IF NOT EXISTS relation_type (
    id INT AUTO_INCREMENT PRIMARY KEY,
    guide_version_id INT NOT NULL,
    name VARCHAR(64) NOT NULL,
    abbr VARCHAR(16) NOT NULL,
    description VARCHAR(255),
    is_binary INT NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS global_document (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(255) NOT NULL,
    file_name VARCHAR(255),
    file_type VARCHAR(64),
    extracted_text LONGTEXT,
    uploaded_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS task (
    id INT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(255) NOT NULL,
    description VARCHAR(1024),
    status VARCHAR(32) NOT NULL DEFAULT '标注中',
    creator_id BIGINT NOT NULL,
    guide_version_id INT NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    stage_changed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    deadline TIMESTAMP NULL,
    segmentation_deadline TIMESTAMP NULL,
    seg_reminder_hours_before INT NOT NULL DEFAULT 24,
    annot_reminder_hours_before INT NOT NULL DEFAULT 24,
    seg_deadline_reminded_at TIMESTAMP NULL,
    annot_deadline_reminded_at TIMESTAMP NULL,
    workflow_version INT NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS task_member (
    id INT AUTO_INCREMENT PRIMARY KEY,
    task_id INT NOT NULL,
    user_id BIGINT NOT NULL,
    role_in_task VARCHAR(32) NOT NULL
);

CREATE TABLE IF NOT EXISTS task_document (
    id INT AUTO_INCREMENT PRIMARY KEY,
    task_id INT NOT NULL,
    source_type VARCHAR(32) NOT NULL DEFAULT 'GLOBAL',
    global_doc_id BIGINT,
    file_name VARCHAR(255),
    file_path VARCHAR(512),
    extracted_text LONGTEXT,
    uploaded_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    status VARCHAR(32) NOT NULL DEFAULT '标注中',
    arbitrator_id BIGINT
);

CREATE TABLE IF NOT EXISTS message (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    type VARCHAR(32) NOT NULL DEFAULT 'INFO',
    title VARCHAR(255) NOT NULL,
    content VARCHAR(2000),
    task_id INT,
    task_document_id INT,
    data_id INT,
    is_read INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS annotation (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_id BIGINT NOT NULL,
    document_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    record_type VARCHAR(32) NOT NULL DEFAULT 'ANNOTATION',
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    is_final INT NOT NULL DEFAULT 0,
    guide_version_id BIGINT,
    guide_snapshot LONGTEXT,
    submitted_at TIMESTAMP NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    reject_reason VARCHAR(500),
    layout_json LONGTEXT
);

CREATE TABLE IF NOT EXISTS proposition (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    annotation_id BIGINT NOT NULL,
    display_id VARCHAR(32) NOT NULL,
    sequence_no INT NOT NULL,
    start_pos INT NOT NULL,
    end_pos INT NOT NULL,
    selected_text LONGTEXT NOT NULL,
    label_l1 VARCHAR(32),
    label_l2 VARCHAR(32),
    label_path VARCHAR(128),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS argument_relation (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    annotation_id BIGINT NOT NULL,
    display_id VARCHAR(32) NOT NULL,
    sequence_no INT NOT NULL,
    relation_type VARCHAR(16) NOT NULL,
    expression VARCHAR(512),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS relation_member (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    relation_id BIGINT NOT NULL,
    member_type VARCHAR(32) NOT NULL,
    proposition_id BIGINT,
    child_relation_id BIGINT,
    member_role VARCHAR(32),
    member_order INT NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS arbitration_snapshot (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_id INT NOT NULL,
    task_document_id INT NOT NULL,
    arbitrator_id BIGINT NOT NULL,
    adopted_from VARCHAR(64),
    final_result INT NOT NULL DEFAULT 0,
    arbitrated_at TIMESTAMP NULL,
    based_on_annotator_id BIGINT
);

CREATE TABLE IF NOT EXISTS segmentation_snapshot (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_id INT NOT NULL,
    task_document_id INT NOT NULL,
    arbitrator_id BIGINT NOT NULL,
    annotation_id BIGINT NOT NULL,
    adopted_from_user_id BIGINT,
    final_result INT NOT NULL DEFAULT 0,
    arbitrated_at TIMESTAMP NULL,
    UNIQUE(task_id, task_document_id)
);

-- 新增：能力训练模块表（课程案例扩展信息 + 训练任务 + 学生实训作答与诊断记录）
CREATE TABLE IF NOT EXISTS training_case_meta (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    case_code VARCHAR(32) NOT NULL UNIQUE,
    global_doc_id BIGINT NOT NULL,
    gold_annotation_id BIGINT NOT NULL,
    subtitle VARCHAR(255),
    case_no VARCHAR(128),
    category VARCHAR(128),
    case_type VARCHAR(32),
    difficulty VARCHAR(32),
    estimated_minutes INT NOT NULL DEFAULT 20,
    course_name VARCHAR(128),
    dispute_focus LONGTEXT,
    learning_goal LONGTEXT,
    teacher_note LONGTEXT,
    proposition_count INT NOT NULL DEFAULT 0,
    relation_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS training_assignment_task (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(255) NOT NULL,
    case_code VARCHAR(32) NOT NULL,
    training_mode VARCHAR(32) NOT NULL DEFAULT 'FULL_GRAPH',
    course_class VARCHAR(128) NOT NULL DEFAULT '2024级法学本科实训班',
    description LONGTEXT,
    deadline VARCHAR(64),
    allow_retry INT NOT NULL DEFAULT 1,
    instant_feedback INT NOT NULL DEFAULT 1,
    creator_id BIGINT NOT NULL DEFAULT 2,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS training_attempt (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    task_id BIGINT NULL,
    case_code VARCHAR(32) NOT NULL,
    training_mode VARCHAR(32) NOT NULL,
    attempt_no INT NOT NULL DEFAULT 1,
    total_score INT NOT NULL DEFAULT 0,
    element_score INT NOT NULL DEFAULT 0,
    relation_score INT NOT NULL DEFAULT 0,
    structure_score INT NOT NULL DEFAULT 0,
    student_payload_json LONGTEXT NOT NULL,
    diff_report_json LONGTEXT NOT NULL,
    reflection_note LONGTEXT,
    teacher_comment LONGTEXT,
    submitted_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
