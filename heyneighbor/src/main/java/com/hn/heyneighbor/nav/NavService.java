package com.hn.heyneighbor.nav;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * The navigation each role will have in the finished application.
 * Screens that are not built yet are visible placeholders.
 * Hiding a link is not security: access is checked by AuthInterceptor.
 */
@Service
public class NavService {

    private static final Map<String, List<NavItem>> NAV = Map.of(

            "administrator", List.of(
                    new NavItem("Manage Users", "/admin/users", true, "👥", "Search users; activate, deactivate, suspend or ban accounts"),
                    new NavItem("Roles and Permissions", "/admin/roles", true, "🔑", "Assign roles and control what each role may do"),
                    new NavItem("Organization Approvals", "/admin/partners", true, "✅", "Approve, reject or deactivate community partner registrations"),
                    new NavItem("Manage Categories", "/admin/categories", true, "🗂️", "Add, rename and deactivate listing categories"),
                    new NavItem("Platform Content", "/admin/content", true, "🧾", "Search and act on listings, profiles and reviews"),
                    new NavItem("Review Reports", "/admin/activity", true, "🚩", "Review escalated reports and cases"),
                    new NavItem("Generate Reports", "/admin/reports", true, "📊", "Usage and activity reports"),
                    new NavItem("System Activity", "/admin/activity", true, "📈", "New accounts, listings, exchanges and open cases"),
                    new NavItem("System Settings", "/admin/settings", true, "⚙️", "Search radius, fulfillment methods and account policies"),
                    new NavItem("Staff Accounts", "/admin/staff", true, "🧑‍💼", "Create Moderator, Support Coordinator and Administrator accounts")
            ),

            "community_user", List.of(
                    new NavItem("Browse Listings", "/community/listings", true, "🔎", "Search free items and services near you"),
                    new NavItem("Post a Listing", "/community/listings/new", true, "➕", "Give away or trade something"),
                    new NavItem("My Listings", "/community/my/listings", true, "📋", "Edit, deactivate, reserve or remove your listings"),
                    new NavItem("Requests & Exchanges", "/community/exchanges", true, "🤝", "Requests, trade offers and exchanges"),
                    new NavItem("Messages", "/community/messages", true, "💬", "Talk with neighbors"),
                    new NavItem("Favorites", "/community/favorites", true, "⭐", "Listings you saved"),
                    new NavItem("Recently Viewed", "/community/recent", true, "🕘", "Listings you opened lately"),
                    new NavItem("Reviews", "/community/reviews", true, "📝", "Rate people after an exchange"),
                    new NavItem("Notifications", "/community/notifications", true, "🔔", "Updates about your account and exchanges"),
                    new NavItem("Report a Problem", "/community/report", true, "⚠️", "Report a listing, person, message, review or exchange")
            ),
            "community_partner", List.of(
                    new NavItem("Requests for Our Listings", "/partner/requests", true, "📨", "See who has asked for your goods and services"),
                    new NavItem("Our Listings", "/partner/listings", true, "📦", "Post and manage your organization's resources"),
                    new NavItem("Distribution and Service History", "/partner/history", true, "🤝", "View previous listings and completed distributions"),
                    new NavItem("Messages", "/partner/messages", true, "💬", "Talk with the people you serve"),
                    new NavItem("Organization Profile", "/partner/organization", true, "🏢", "Hours, services and contact details"),
                    new NavItem("Feedback", "/partner/feedback", true, "⭐", "Reviews of your organization"),
                    new NavItem("Report a Problem", "/partner/reports", true, "🚩", "Report inappropriate behavior or exchange problems")
            ),

            "moderator", List.of(
                    new NavItem("Reported Listings", "/moderator/reports", true, "🚩", "Review listings that have been reported"),
                    new NavItem("Reported Users", "/moderator/queue/user", true, "👤", "Review a person's conduct, warn, restrict or escalate"),
                    new NavItem("Reported Reviews", "/moderator/queue/review", true, "⭐", "Moderate reported ratings and comments"),
                    new NavItem("Reported Messages", "/moderator/queue/message", true, "💬", "Review messages reported by users"),
                    new NavItem("Moderation Cases", "/moderator/cases", true, "📁", "Every case, who handled it and the outcome"),
                    new NavItem("Warnings and Restrictions", "/moderator/cases?view=sanctions", true, "⛔", "Warnings given and restrictions in force"),
                    new NavItem("Escalations", "/moderator/cases?view=escalated", true, "⬆️", "Cases sent to a coordinator or administrator")
            ),
            "support_coordinator", List.of(
                    new NavItem(
                            "📬 Open Support Requests",
                            "/support/requests",
                            true,
                            "🎧",
                            "Search and browse requests that need help"
                    ),

                    new NavItem(
                            "🚚 Exchange Assistance",
                            "/support/exchange-assistance",
                            true,
                            "🚚",
                            "Help resolve pickup, drop-off and exchange issues"
                    ),

                    new NavItem(
                            "🔐 Account Assistance",
                            "/support/account-assistance",
                            true,
                            "🔐",
                            "Help users with account and application problems"
                    ),

                    new NavItem(
                            "🏢 Partner Assistance",
                            "/support/partner-assistance",
                            true,
                            "🏢",
                            "Help connect users with community partner resources"
                    ),

                    new NavItem(
                            "⚖️ Exchange Disputes",
                            "/support/exchange-disputes",
                            true,
                            "⚖️",
                            "Review and resolve disputed exchanges"
                    ),

                    new NavItem(
                            "📊 Support Reports",
                            "/support/reports",
                            true,
                            "📊",
                            "View recurring support issues and trends"
                    ),
                    new NavItem(
                            "🔔 Notifications",
                            "/support/notifications",
                            true,
                            "🔔",
                            "View account and support notifications"
                    )
            )
    );
    public List<NavItem> forRole(String roleName) {
        return NAV.getOrDefault(roleName, List.of());
    }
}