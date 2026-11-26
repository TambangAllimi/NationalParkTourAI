/*
  R-2 여행기 버튼 줄
  - 읽기 모드: [저장] [공유]
  - 수정 모드: [취소] [저장]
  저장 상태: 'idle' | 'saving' | 'saved' | 'error'
  저장해도 다른 화면으로 이동하지 않아요(R-2 그대로, '저장했어요'만 표시).
*/
function StoryActions({ isEditing, saveStatus, saveError, canSave, onSave, onCancelEdit, onShare }) {
  const isSaving = saveStatus === 'saving'
  return (
    <div className="r2-story-actions">
      <div className="r2-action-row">
        {isEditing ? (
          <button type="button" className="r2-action" onClick={onCancelEdit} disabled={isSaving}>
            취소
          </button>
        ) : null}
        <button
          type="button"
          className={`r2-action${isEditing ? ' is-primary' : ''}`}
          onClick={onSave}
          disabled={isSaving || !canSave}
        >
          {isSaving ? '저장 중…' : '저장'}
        </button>
        {!isEditing && (
          <button type="button" className="r2-action" onClick={onShare}>
            공유
          </button>
        )}
      </div>
      {saveStatus === 'saved' && !isEditing && (
        <p className="r2-save-done" role="status">
          ✓ 저장했어요
        </p>
      )}
      {saveStatus === 'error' && (
        <p className="r2-error" role="alert">
          {saveError}
        </p>
      )}
    </div>
  )
}

export default StoryActions
