-- 只回退本批次未编辑且未被生成记录引用的模板
SET NAMES utf8mb4;
START TRANSACTION;
CREATE TEMPORARY TABLE opsli_react_revert (id BIGINT PRIMARY KEY);
INSERT INTO opsli_react_revert
SELECT t.id FROM gen_template t JOIN gen_template_detail d ON d.parent_id=t.id
WHERE (t.id,t.temp_name) IN ((2050101000000000100,'ReactArcoDesign'),(2050101000000000200,'ReactAntDesign'))
  AND t.remark='opsli-react-v1' AND t.version=1 AND t.create_time=t.update_time
  AND NOT EXISTS (SELECT 1 FROM gen_logs l WHERE l.template_id=t.id)
GROUP BY t.id
HAVING COUNT(*)=10 AND MIN(d.id)=t.id+1 AND MAX(d.id)=t.id+10
   AND SUM(d.version=1 AND d.create_time=d.update_time)=10;
SELECT id FROM opsli_react_revert;
DELETE d FROM gen_template_detail d JOIN opsli_react_revert r ON r.id=d.parent_id;
DELETE t FROM gen_template t JOIN opsli_react_revert r ON r.id=t.id;
DROP TEMPORARY TABLE opsli_react_revert;
COMMIT;
