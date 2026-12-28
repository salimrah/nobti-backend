-- The Java packages moved from ma.noba to ma.nobti. Waiting reminders name their class.
UPDATE qrtz_job_details SET job_class_name = 'ma.nobti.' || substr(job_class_name, length('ma.noba.') + 1)
WHERE job_class_name LIKE 'ma.noba.%';
