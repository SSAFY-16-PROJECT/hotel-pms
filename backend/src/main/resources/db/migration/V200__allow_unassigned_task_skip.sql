-- 퇴실 정비로 대체된 미배정 연박 정비도 담당자 없이 SKIPPED로 닫을 수 있게(FR-B6-04)
ALTER TABLE housekeeping_task DROP CONSTRAINT housekeeping_task_assignee;

ALTER TABLE housekeeping_task ADD CONSTRAINT housekeeping_task_assignee CHECK (
    (status = 'UNASSIGNED' AND assignee_id IS NULL)
    OR (status IN ('ASSIGNED', 'IN_PROGRESS', 'DONE') AND assignee_id IS NOT NULL)
    OR status = 'SKIPPED');
