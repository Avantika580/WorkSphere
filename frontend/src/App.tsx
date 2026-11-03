import { Navigate, Route, Routes } from "react-router-dom";
import { useAuth } from "./auth";
import OrgLayout from "./components/OrgLayout";
import ActivityPage from "./pages/ActivityPage";
import BoardPage from "./pages/BoardPage";
import LoginPage from "./pages/LoginPage";
import MembersPage from "./pages/MembersPage";
import OrgsPage from "./pages/OrgsPage";
import ProjectsPage from "./pages/ProjectsPage";

export default function App() {
  const { user, loading } = useAuth();
  if (loading) return <div className="center muted">Loading…</div>;

  if (!user) {
    return (
      <Routes>
        <Route path="/login" element={<LoginPage mode="login" />} />
        <Route path="/register" element={<LoginPage mode="register" />} />
        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes>
    );
  }
  return (
    <Routes>
      <Route path="/" element={<OrgsPage />} />
      <Route path="/orgs/:orgId" element={<OrgLayout />}>
        <Route index element={<Navigate to="board" replace />} />
        <Route path="board" element={<BoardPage />} />
        <Route path="projects" element={<ProjectsPage />} />
        <Route path="members" element={<MembersPage />} />
        <Route path="activity" element={<ActivityPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
