from fastapi import APIRouter, Depends, Header
from typing import Optional
from app.schemas.chat_request import ChatRequest
from app.schemas.chat_response import ChatResponse
from app.security.internal_auth import verify_internal_auth
from app.agent.orchestrator import orchestrator

router = APIRouter(prefix="/internal/v1/ai", tags=["AI Chat"])

@router.post("/chat", response_model=ChatResponse)
async def chat_endpoint(
    request: ChatRequest,
    store_id: str = Depends(verify_internal_auth),
    x_user_id: Optional[str] = Header(None, alias="X-User-Id"),
    x_user_role: Optional[str] = Header(None, alias="X-User-Role")
) -> ChatResponse:
    user_role = x_user_role or "Staff"
    return await orchestrator.run(request, store_id=store_id, user_id=x_user_id, user_role=user_role)
