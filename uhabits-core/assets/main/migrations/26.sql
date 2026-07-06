alter table habits add column category text not null default '';
create table SyncQueue (
    id integer primary key autoincrement,
    habit_uuid text not null,
    entry_date text,
    op_type integer not null,
    created_at integer not null
);
create index idx_sync_queue_uuid on SyncQueue(habit_uuid, entry_date);
