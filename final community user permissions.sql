-- ============================================================
-- HeyNeighbor - Final Presentation - Community User
-- Gives the community_user role every permission its pages check (AccessRules.java).
-- Without this, the new pages show "Access denied".
-- Safe to run more than once.
-- ============================================================

-- 0. Columns the Requests & Exchanges page uses ------------------------------------------
-- Adds them only if your database doesn't have them yet (nothing changes if it already does).
ALTER TABLE request  ADD COLUMN IF NOT EXISTS offered_description   TEXT;
ALTER TABLE request  ADD COLUMN IF NOT EXISTS decline_reason        TEXT;
ALTER TABLE request  ADD COLUMN IF NOT EXISTS responded_by_user_id  INTEGER REFERENCES user_account(user_id);
ALTER TABLE exchange ADD COLUMN IF NOT EXISTS fulfillment_method_id INTEGER REFERENCES fulfillment_method(method_id);
ALTER TABLE exchange ADD COLUMN IF NOT EXISTS completed_by_user_id  INTEGER REFERENCES user_account(user_id);
ALTER TABLE exchange ADD COLUMN IF NOT EXISTS cancelled_at          TIMESTAMPTZ;
ALTER TABLE exchange ADD COLUMN IF NOT EXISTS cancel_reason         TEXT;

-- 1. Permissions ------------------------------------------------------------------------
INSERT INTO permission (permission_code, permission_area, is_admin_only, description) VALUES
    ('listing.browse',       'listings',      false, 'Browse and search listings'),
    ('listing.create',       'listings',      false, 'Create a new listing'),
    ('listing.edit_own',     'listings',      false, 'View, edit, deactivate, reserve and remove own listings'),
    ('exchange.participate', 'exchanges',     false, 'Request items, propose trades, accept or reject, complete exchanges'),
    ('review.create',        'reviews',       false, 'Rate and review a completed exchange'),
    ('message.send',         'messages',      false, 'Send and read direct messages'),
    ('notification.view',    'notifications', false, 'View own notifications'),
    ('profile.edit_own',     'profile',       false, 'Edit own profile: name, contact, picture, bio'),
    ('report.create',        'reports',       false, 'Report a listing, user, message, review or exchange')
ON CONFLICT (permission_code) DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT r.role_id, p.permission_id
FROM role r, permission p
WHERE r.role_name = 'community_user'
  AND p.permission_code IN ('listing.browse', 'listing.create', 'listing.edit_own', 'exchange.participate',
                            'review.create', 'message.send', 'notification.view', 'profile.edit_own',
                            'report.create')
ON CONFLICT DO NOTHING;

-- 2. Check: should list all 9 codes (the 10th result tab in Neon) ------------------------------------------------------
SELECT p.permission_code
FROM role_permission rp
JOIN role r       ON r.role_id = rp.role_id
JOIN permission p ON p.permission_id = rp.permission_id
WHERE r.role_name = 'community_user'
ORDER BY p.permission_code;


-- 3. Queries for the demo (run after each step to show the database changed) ---------------

-- 3a. Requests and trade proposals, newest first
SELECT pr.request_id, l.title AS listing, u.display_name AS requester, pr.request_status,
       pr.offered_listing_id, pr.message, pr.requested_at, pr.responded_at
FROM request pr
JOIN listing l      ON l.listing_id = pr.listing_id
JOIN user_account u ON u.user_id = pr.requester_user_id
ORDER BY pr.requested_at DESC
LIMIT 10;

-- 3b. Exchanges and the listing status they leave behind (active -> reserved -> completed)
SELECT e.exchange_id, l.title, e.exchange_status, l.listing_status, l.quantity_available,
       e.created_at, e.completed_at
FROM exchange e
JOIN listing l ON l.listing_id = e.listing_id
ORDER BY e.created_at DESC
LIMIT 10;

-- 3c. Reviews (overall, reliability, friendliness)
SELECT r.review_id, a.display_name AS reviewer, b.display_name AS reviewee,
       r.overall_rating, r.reliability_rating, r.friendliness_rating, r.comment, r.created_at
FROM review r
JOIN user_account a ON a.user_id = r.reviewer_user_id
JOIN user_account b ON b.user_id = r.reviewee_user_id
ORDER BY r.created_at DESC
LIMIT 10;

-- 3d. Reports and which role they were routed to
SELECT rp.report_id, rp.report_type, rp.reason, rp.report_status, ro.role_name AS routed_to, rp.created_at
FROM report rp
LEFT JOIN role ro ON ro.role_id = rp.routed_to_role_id
ORDER BY rp.created_at DESC
LIMIT 10;

-- 3e. Notifications, newest first
SELECT n.notification_id, u.display_name, n.notification_type, n.title, n.is_read, n.created_at
FROM notification n
JOIN user_account u ON u.user_id = n.user_id
ORDER BY n.created_at DESC
LIMIT 10;
