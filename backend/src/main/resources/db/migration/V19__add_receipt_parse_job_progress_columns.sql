alter table receipt_parse_jobs
    add column if not exists stage varchar(80);

alter table receipt_parse_jobs
    add column if not exists error_code varchar(120);
