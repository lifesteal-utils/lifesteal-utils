-- CreateTable
CREATE TABLE "teams" (
    "id" CHAR(3) NOT NULL,
    "name" TEXT NOT NULL,
    "leader_uuid" TEXT NOT NULL,
    "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "teams_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "team_members" (
    "id" SERIAL NOT NULL,
    "team_id" CHAR(3) NOT NULL,
    "player_uuid" TEXT NOT NULL,
    "joined_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "team_members_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "team_player_invites" (
    "id" SERIAL NOT NULL,
    "team_id" CHAR(3) NOT NULL,
    "player_uuid" TEXT NOT NULL,
    "invited_by_uuid" TEXT NOT NULL,
    "invited_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "team_player_invites_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "alliances_v2" (
    "id" CHAR(3) NOT NULL,
    "name" TEXT NOT NULL,
    "description" TEXT NOT NULL DEFAULT '',
    "color" INTEGER NOT NULL DEFAULT 5635925,
    "owner_uuid" TEXT NOT NULL,
    "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "alliances_v2_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "alliance_v2_members" (
    "id" SERIAL NOT NULL,
    "alliance_id" CHAR(3) NOT NULL,
    "player_uuid" TEXT NOT NULL,
    "joined_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "alliance_v2_members_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "alliance_v2_teams" (
    "id" SERIAL NOT NULL,
    "alliance_id" CHAR(3) NOT NULL,
    "team_id" CHAR(3) NOT NULL,
    "added_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "alliance_v2_teams_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "alliance_v2_team_invites" (
    "id" SERIAL NOT NULL,
    "alliance_id" CHAR(3) NOT NULL,
    "team_id" CHAR(3) NOT NULL,
    "invited_by_uuid" TEXT NOT NULL,
    "invited_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "alliance_v2_team_invites_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "alliance_v2_player_invites" (
    "id" SERIAL NOT NULL,
    "alliance_id" CHAR(3) NOT NULL,
    "player_uuid" TEXT NOT NULL,
    "invited_by_uuid" TEXT NOT NULL,
    "invited_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "alliance_v2_player_invites_pkey" PRIMARY KEY ("id")
);

-- CreateIndex
CREATE INDEX "teams_leader_uuid_idx" ON "teams"("leader_uuid");

-- CreateIndex
CREATE INDEX "teams_name_idx" ON "teams"("name");

-- CreateIndex
CREATE INDEX "team_members_player_uuid_idx" ON "team_members"("player_uuid");

-- CreateIndex
CREATE UNIQUE INDEX "team_members_team_id_player_uuid_key" ON "team_members"("team_id", "player_uuid");

-- CreateIndex
CREATE INDEX "team_player_invites_player_uuid_idx" ON "team_player_invites"("player_uuid");

-- CreateIndex
CREATE UNIQUE INDEX "team_player_invites_team_id_player_uuid_key" ON "team_player_invites"("team_id", "player_uuid");

-- CreateIndex
CREATE INDEX "alliances_v2_owner_uuid_idx" ON "alliances_v2"("owner_uuid");

-- CreateIndex
CREATE INDEX "alliances_v2_name_idx" ON "alliances_v2"("name");

-- CreateIndex
CREATE INDEX "alliance_v2_members_player_uuid_idx" ON "alliance_v2_members"("player_uuid");

-- CreateIndex
CREATE UNIQUE INDEX "alliance_v2_members_alliance_id_player_uuid_key" ON "alliance_v2_members"("alliance_id", "player_uuid");

-- CreateIndex
CREATE INDEX "alliance_v2_teams_team_id_idx" ON "alliance_v2_teams"("team_id");

-- CreateIndex
CREATE UNIQUE INDEX "alliance_v2_teams_alliance_id_team_id_key" ON "alliance_v2_teams"("alliance_id", "team_id");

-- CreateIndex
CREATE INDEX "alliance_v2_team_invites_team_id_idx" ON "alliance_v2_team_invites"("team_id");

-- CreateIndex
CREATE UNIQUE INDEX "alliance_v2_team_invites_alliance_id_team_id_key" ON "alliance_v2_team_invites"("alliance_id", "team_id");

-- CreateIndex
CREATE INDEX "alliance_v2_player_invites_player_uuid_idx" ON "alliance_v2_player_invites"("player_uuid");

-- CreateIndex
CREATE UNIQUE INDEX "alliance_v2_player_invites_alliance_id_player_uuid_key" ON "alliance_v2_player_invites"("alliance_id", "player_uuid");

-- AddForeignKey
ALTER TABLE "team_members" ADD CONSTRAINT "team_members_team_id_fkey" FOREIGN KEY ("team_id") REFERENCES "teams"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "team_player_invites" ADD CONSTRAINT "team_player_invites_team_id_fkey" FOREIGN KEY ("team_id") REFERENCES "teams"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "alliance_v2_members" ADD CONSTRAINT "alliance_v2_members_alliance_id_fkey" FOREIGN KEY ("alliance_id") REFERENCES "alliances_v2"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "alliance_v2_teams" ADD CONSTRAINT "alliance_v2_teams_alliance_id_fkey" FOREIGN KEY ("alliance_id") REFERENCES "alliances_v2"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "alliance_v2_teams" ADD CONSTRAINT "alliance_v2_teams_team_id_fkey" FOREIGN KEY ("team_id") REFERENCES "teams"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "alliance_v2_team_invites" ADD CONSTRAINT "alliance_v2_team_invites_alliance_id_fkey" FOREIGN KEY ("alliance_id") REFERENCES "alliances_v2"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "alliance_v2_team_invites" ADD CONSTRAINT "alliance_v2_team_invites_team_id_fkey" FOREIGN KEY ("team_id") REFERENCES "teams"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "alliance_v2_player_invites" ADD CONSTRAINT "alliance_v2_player_invites_alliance_id_fkey" FOREIGN KEY ("alliance_id") REFERENCES "alliances_v2"("id") ON DELETE CASCADE ON UPDATE CASCADE;
