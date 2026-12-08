-- scope was originally designed to control theme availability across apps and platforms.
-- Platform-specific theme selection can be handled independently by each platform,
-- while app-specific visibility can be controlled by the app_scope column in the items table.
ALTER TABLE "themes" DROP COLUMN "scope";