-- =============================================================================
-- WakeNote v1.0 - Supabase PostgreSQL Schema, Triggers, RLS & Realtime
-- Run this script once in Supabase Dashboard -> SQL Editor.
-- =============================================================================

-- Keep updated_at server-authoritative on every INSERT/UPDATE (clock-skew safe)
create or replace function public.handle_updated_at()
returns trigger
language plpgsql
as $$
begin
  new.updated_at := now();
  return new;
end;
$$;

-- -----------------------------------------------------------------------------
-- 1. Folders
-- -----------------------------------------------------------------------------
create table if not exists public.folders (
  id uuid primary key,
  user_id uuid not null references auth.users(id) on delete cascade default auth.uid(),
  name text not null,
  color_hex text,
  sort_order int not null default 0,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);

-- -----------------------------------------------------------------------------
-- 2. Tags
-- -----------------------------------------------------------------------------
create table if not exists public.tags (
  id uuid primary key,
  user_id uuid not null references auth.users(id) on delete cascade default auth.uid(),
  name text not null,
  color_hex text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);

-- -----------------------------------------------------------------------------
-- 3. Notes (Smart Reminders + PC Boot / Wake Toggle)
-- -----------------------------------------------------------------------------
create table if not exists public.notes (
  id uuid primary key,
  user_id uuid not null references auth.users(id) on delete cascade default auth.uid(),
  folder_id uuid references public.folders(id) on delete set null,
  title text not null default '',
  content text not null default '',
  is_pinned boolean not null default false,
  color_hex text,
  -- Scheduled Reminder configuration
  reminder_enabled boolean not null default false,
  reminder_type text not null default 'NONE'
    check (reminder_type in ('NONE', 'TIME_ONLY', 'DATE_TIME')),
  remind_at timestamptz,                -- Used when reminder_type = 'DATE_TIME'
  remind_local_time time,               -- Used when reminder_type = 'TIME_ONLY' (e.g. 12:00:00)
  remind_timezone text,                 -- IANA timezone (e.g. 'Asia/Baku')
  remind_repeat_daily boolean not null default false,
  -- Special Desktop feature: repeat on every PC boot/wake until turned off
  wake_reminder_enabled boolean not null default false,
  -- Sync metadata (soft-delete preserves cross-device deletion propagation)
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);

-- -----------------------------------------------------------------------------
-- 4. Note <-> Tag Join Table (uniform soft-delete delta sync)
-- -----------------------------------------------------------------------------
create table if not exists public.note_tags (
  note_id uuid not null references public.notes(id) on delete cascade,
  tag_id uuid not null references public.tags(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade default auth.uid(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  primary key (note_id, tag_id)
);

-- -----------------------------------------------------------------------------
-- Indexes for fast delta pulls & active wake-note lookups
-- -----------------------------------------------------------------------------
create index if not exists idx_folders_sync on public.folders(user_id, updated_at);
create index if not exists idx_tags_sync on public.tags(user_id, updated_at);
create index if not exists idx_notes_sync on public.notes(user_id, updated_at);
create index if not exists idx_note_tags_sync on public.note_tags(user_id, updated_at);
create index if not exists idx_notes_wake_active on public.notes(user_id)
  where wake_reminder_enabled = true and deleted_at is null;

-- -----------------------------------------------------------------------------
-- Triggers
-- -----------------------------------------------------------------------------
drop trigger if exists trg_folders_updated on public.folders;
create trigger trg_folders_updated
  before insert or update on public.folders
  for each row execute function public.handle_updated_at();

drop trigger if exists trg_tags_updated on public.tags;
create trigger trg_tags_updated
  before insert or update on public.tags
  for each row execute function public.handle_updated_at();

drop trigger if exists trg_notes_updated on public.notes;
create trigger trg_notes_updated
  before insert or update on public.notes
  for each row execute function public.handle_updated_at();

drop trigger if exists trg_note_tags_updated on public.note_tags;
create trigger trg_note_tags_updated
  before insert or update on public.note_tags
  for each row execute function public.handle_updated_at();

-- -----------------------------------------------------------------------------
-- Row Level Security (strict per-user data isolation)
-- -----------------------------------------------------------------------------
alter table public.folders enable row level security;
alter table public.tags enable row level security;
alter table public.notes enable row level security;
alter table public.note_tags enable row level security;

drop policy if exists "folders_owner" on public.folders;
create policy "folders_owner" on public.folders
  for all
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

drop policy if exists "tags_owner" on public.tags;
create policy "tags_owner" on public.tags
  for all
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

drop policy if exists "notes_owner" on public.notes;
create policy "notes_owner" on public.notes
  for all
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

drop policy if exists "note_tags_owner" on public.note_tags;
create policy "note_tags_owner" on public.note_tags
  for all
  using (auth.uid() = user_id)
  with check (
    auth.uid() = user_id
    and exists (select 1 from public.notes n where n.id = note_id and n.user_id = auth.uid())
    and exists (select 1 from public.tags t where t.id = tag_id and t.user_id = auth.uid())
  );

-- -----------------------------------------------------------------------------
-- Realtime Publication (soft-deletes are UPDATEs, so default replica identity works)
-- -----------------------------------------------------------------------------
do $$
begin
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'folders'
  ) then
    alter publication supabase_realtime add table public.folders;
  end if;
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'tags'
  ) then
    alter publication supabase_realtime add table public.tags;
  end if;
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'notes'
  ) then
    alter publication supabase_realtime add table public.notes;
  end if;
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'note_tags'
  ) then
    alter publication supabase_realtime add table public.note_tags;
  end if;
end;
$$;
