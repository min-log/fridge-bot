import { Navigate, Route, Routes } from 'react-router'
import { useAuth } from './auth/useAuth'
import Layout from './components/Layout'
import { FullScreenMessage } from './components/ui'
import FridgePage from './home/FridgePage'
import JoinPage from './pages/JoinPage'
import LoginPage from './pages/LoginPage'
import AddedItemsPage from './pages/AddedItemsPage'
import AddItemsPage from './pages/AddItemsPage'
import OAuthCallbackPage from './pages/OAuthCallbackPage'
import ReceiptPage from './pages/ReceiptPage'
import FridgeChatPage from './pages/FridgeChatPage'
import MenuChatPage from './pages/MenuChatPage'
import MenuRecipePage from './pages/MenuRecipePage'
import RecipePage from './pages/RecipePage'
import ShoppingPage from './pages/ShoppingPage'
import RecipesPage from './pages/RecipesPage'
import SavedRecipesPage from './pages/SavedRecipesPage'
import SpendingPage from './pages/SpendingPage'
import AiUsagePage from './pages/AiUsagePage'
import StatsPage from './pages/StatsPage'

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/oauth/callback" element={<OAuthCallbackPage />} />
      <Route path="/join" element={<JoinPage />} />
      <Route element={<RequireAuth />}>
        <Route index element={<FridgePage />} />
        <Route path="items/add" element={<AddItemsPage />} />
        <Route path="items/added" element={<AddedItemsPage />} />
        <Route path="receipts/:id" element={<ReceiptPage />} />
        <Route path="spending" element={<SpendingPage />} />
        <Route path="ai-usage" element={<AiUsagePage />} />
        <Route path="stats" element={<StatsPage />} />
        <Route path="chat" element={<FridgeChatPage />} />
        <Route path="menus" element={<MenuChatPage />} />
        <Route path="menus/:name/recipe" element={<MenuRecipePage />} />
        <Route path="recipes" element={<RecipesPage />} />
        <Route path="recipes/saved" element={<SavedRecipesPage />} />
        <Route path="recipes/:id" element={<RecipePage />} />
        <Route path="shopping" element={<ShoppingPage />} />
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
