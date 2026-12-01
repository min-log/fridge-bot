import { Navigate, Route, Routes } from 'react-router'
import { useAuth } from './auth/useAuth'
import Layout from './components/Layout'
import { FullScreenMessage } from './components/ui'
import FridgePage from './home/FridgePage'
import JoinPage from './pages/JoinPage'
import LoginPage from './pages/LoginPage'
import NewItemPage from './pages/NewItemPage'
import OAuthCallbackPage from './pages/OAuthCallbackPage'

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/oauth/callback" element={<OAuthCallbackPage />} />
      <Route path="/join" element={<JoinPage />} />
      <Route element={<RequireAuth />}>
        <Route index element={<FridgePage />} />
        <Route path="items/new" element={<NewItemPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}

function RequireAuth() {
  const { status } = useAuth()
  if (status === 'loading') return <FullScreenMessage text="불러오는 중…" />
  if (status === 'signedOut') return <Navigate to="/login" replace />
  return <Layout />
}
