-- ============================================================
-- 基于 LangChain4j 的个人 AI 任务助理 - MySQL 初始化脚本
-- 目标版本: MySQL 8.0+ / MySQL 9.4
-- ============================================================

CREATE DATABASE IF NOT EXISTS `java_ai_assistant`
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_unicode_ci;

USE `java_ai_assistant`;

-- 1. 用户表
CREATE TABLE IF NOT EXISTS `sys_user` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  `username`      VARCHAR(64)  NOT NULL COMMENT '登录用户名（唯一）',
  `password_hash` VARCHAR(128) NOT NULL COMMENT 'BCrypt 密码哈希',
  `nickname`      VARCHAR(64)  NOT NULL DEFAULT '同学' COMMENT '昵称',
  `created_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_user_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统用户表';

-- 2. 已确认学习计划主表
CREATE TABLE IF NOT EXISTS `study_plan` (
  `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '计划ID',
  `user_id`           BIGINT       NOT NULL COMMENT '所属用户ID',
  `title`             VARCHAR(128) NOT NULL COMMENT '计划标题',
  `goal_summary`      VARCHAR(512) NOT NULL COMMENT '学习目标摘要',
  `exam_date`         DATE         NOT NULL COMMENT '目标考试/截止日期',
  `weekday_limit_min` INT          NOT NULL DEFAULT 45 COMMENT '工作日每日时长上限（分钟）',
  `weekend_limit_min` INT          NOT NULL DEFAULT 90 COMMENT '周末每日时长上限（分钟）',
  `material_name`     VARCHAR(128) NOT NULL DEFAULT 'java-review-outline.txt' COMMENT '关联课程资料文件名',
  `status`            VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT '状态: ACTIVE / COMPLETED / ARCHIVED',
  `confirmed_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '确认时间',
  `created_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_study_plan_user_status` (`user_id`, `status`),
  CONSTRAINT `fk_study_plan_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='已确认学习计划主表';

-- 3. 已确认学习任务明细表
CREATE TABLE IF NOT EXISTS `study_task` (
  `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '任务ID',
  `plan_id`           BIGINT       NOT NULL COMMENT '所属计划ID',
  `user_id`           BIGINT       NOT NULL COMMENT '所属用户ID',
  `task_name`         VARCHAR(200) NOT NULL COMMENT '任务名称',
  `task_date`         DATE         NOT NULL COMMENT '计划执行日期',
  `estimated_minutes` INT          NOT NULL COMMENT '预计用时（分钟）',
  `actual_minutes`    INT          NOT NULL DEFAULT 0 COMMENT '实际专注用时（分钟）',
  `source_chapter`    VARCHAR(128) NOT NULL COMMENT '资料出处章节',
  `source_detail`     VARCHAR(512) NOT NULL COMMENT '资料出处知识点详情',
  `status`            VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT '状态: PENDING / DONE',
  `completed_at`      DATETIME     NULL COMMENT '完成时间',
  `sort_order`        INT          NOT NULL DEFAULT 0 COMMENT '同日排序序号',
  `created_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_study_task_plan_date` (`plan_id`, `task_date`),
  KEY `idx_study_task_user_status_date` (`user_id`, `status`, `task_date`),
  CONSTRAINT `fk_study_task_plan` FOREIGN KEY (`plan_id`) REFERENCES `study_plan` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_study_task_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='已确认学习任务明细表';

-- 4. 多轮对话会话与状态表
CREATE TABLE IF NOT EXISTS `chat_session` (
  `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '会话ID',
  `user_id`             BIGINT       NOT NULL COMMENT '所属用户ID',
  `title`               VARCHAR(128) NOT NULL DEFAULT '新的学习规划对话' COMMENT '会话标题',
  `memory_json`         JSON         NULL COMMENT 'LangChain4j ChatMemory 序列化消息数组',
  `parsed_context_json` JSON         NULL COMMENT '已收集的意图上下文（目标/考试日/每日时长限制）',
  `active_draft_id`     BIGINT       NULL COMMENT '当前关联的待确认草稿ID',
  `created_at`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_chat_session_user` (`user_id`),
  CONSTRAINT `fk_chat_session_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='多轮对话会话与状态表';

-- 5. 待确认草稿 / 重排提案表（确认门禁核心）
CREATE TABLE IF NOT EXISTS `plan_draft` (
  `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '草稿ID',
  `session_id`          BIGINT       NULL COMMENT '关联会话ID',
  `user_id`             BIGINT       NOT NULL COMMENT '所属用户ID',
  `draft_type`          VARCHAR(20)  NOT NULL DEFAULT 'NEW_PLAN' COMMENT '类型: NEW_PLAN / RESCHEDULE',
  `target_plan_id`      BIGINT       NULL COMMENT '重排时指向原计划ID',
  `draft_payload_json`  JSON         NOT NULL COMMENT '计划草稿或重排 Diff 快照',
  `validation_passed`   TINYINT      NOT NULL DEFAULT 0 COMMENT 'Java 校验器是否通过: 1=通过, 0=未通过',
  `confirmation_status` VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' COMMENT '确认状态: DRAFT / CONFIRMED / DISCARDED',
  `confirm_token`       VARCHAR(64)  NULL COMMENT '确认签发的一次性校验令牌（UUID）',
  `confirmed_at`        DATETIME     NULL COMMENT '确认时间',
  `created_at`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_plan_draft_user_status` (`user_id`, `confirmation_status`),
  KEY `idx_plan_draft_session` (`session_id`),
  CONSTRAINT `fk_plan_draft_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='待确认计划草稿与重排提案表';

-- 6. 专注计时记录表（支撑特色功能 3）
CREATE TABLE IF NOT EXISTS `focus_session` (
  `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '专注记录ID',
  `task_id`          BIGINT       NOT NULL COMMENT '关联任务ID',
  `user_id`          BIGINT       NOT NULL COMMENT '所属用户ID',
  `started_at`       DATETIME     NOT NULL COMMENT '开始时间',
  `ended_at`         DATETIME     NOT NULL COMMENT '结束时间',
  `duration_minutes` INT          NOT NULL COMMENT '专注时长（分钟）',
  `note`             VARCHAR(256) NULL COMMENT '备注',
  PRIMARY KEY (`id`),
  KEY `idx_focus_session_task` (`task_id`),
  KEY `idx_focus_session_user` (`user_id`),
  CONSTRAINT `fk_focus_session_task` FOREIGN KEY (`task_id`) REFERENCES `study_task` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_focus_session_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='专注计时记录表';

-- 预置默认演示账号：demo / 123456（应用启动时 AuthService 也会确保此账号密码哈希正确）
INSERT INTO `sys_user` (`username`, `password_hash`, `nickname`)
SELECT 'demo', '$2a$10$7EqJtq98hPqEX7fNZaFWoOHi6M1t6f0uS1K5s3h7zG9q4G8wH6J2e', 'Java 期末冲刺演示账号'
WHERE NOT EXISTS (SELECT 1 FROM `sys_user` WHERE `username` = 'demo');
