<!-- AI-02 비서: 대화형 화면. 첫 화면은 대표 작업, 대화 중에는 입력창 위에 대표 작업 칩 -->
<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import Button from 'primevue/button'
import Message from 'primevue/message'
import Textarea from 'primevue/textarea'
import PageHeader from '@/common/components/PageHeader.vue'
import { formatMonthDay, formatTime } from '@/common/format'
import { fetchAssistantMessages, sendAssistantMessage } from '@/api/assistant'
import { useAssistantStore } from '@/stores/assistant'
import { useAuthStore } from '@/stores/auth'
import { useProposalStore } from '@/stores/proposals'
import AssistantAnswer from './AssistantAnswer.vue'
import { ACTION_GROUPS, QUICK_ACTIONS } from './assistantActions'

const MAX_LENGTH = 2000
const ANSWER_LABEL = {
  ANSWER: '조회 결과',
  PROPOSAL: '제안 등록',
  CLARIFY: '확인 요청',
  UNSUPPORTED: '안내',
}

const store = useAssistantStore()
const auth = useAuthStore()
const proposals = useProposalStore()

const businessDate = ref(null)
const userName = ref('')
const loading = ref(true)
const loadFailed = ref(false)
const draft = ref('')
const sending = ref(false)
const inputError = ref('')
const logBox = ref(null)
const input = ref(null)
const atBottom = ref(true)

const entries = computed(() => store.entries)
const isEmpty = computed(() => !loading.value && !loadFailed.value && entries.value.length === 0)
const canSend = computed(() => draft.value.trim().length > 0 && !sending.value)
const dayText = computed(() =>
  businessDate.value ? `영업일 ${formatMonthDay(businessDate.value)} 기준` : '',
)
const actionGroups = computed(() =>
  ACTION_GROUPS.map((group) => ({
    ...group,
    actions: QUICK_ACTIONS.filter((action) => action.group === group.key),
  })),
)

function answerMeta(entry) {
  const time = entry.createdAt ? formatTime(entry.createdAt) : ''
  const label = entry.kind === 'answer' ? ANSWER_LABEL[entry.answer.type] : null
  return [label, time].filter(Boolean).join(' · ')
}

async function scrollToEnd() {
  await nextTick()
  if (logBox.value) {
    logBox.value.scrollTop = logBox.value.scrollHeight
  }
}

function onScroll() {
  const box = logBox.value
  atBottom.value = !box || box.scrollHeight - box.scrollTop - box.clientHeight < 80
}

// 서버 기록(문장만)으로 다시 채우되, 같은 계정·영업일이면 이 탭에서 받은 표·제안 카드를 그대로 둠
async function load() {
  loading.value = true
  loadFailed.value = false
  try {
    const history = await fetchAssistantMessages()
    businessDate.value = history.businessDate
    userName.value = history.userName
    const key = `${auth.user?.id}:${history.businessDate}`
    if (store.key !== key) {
      store.reset(key)
      for (const message of history.messages) {
        store.add(
          message.type === 'USER'
            ? { kind: 'question', content: message.content, createdAt: message.createdAt }
            : { kind: 'note', text: message.content, createdAt: message.createdAt },
        )
      }
    }
  } catch {
    loadFailed.value = true
  } finally {
    loading.value = false
    scrollToEnd()
  }
}

async function send(text = draft.value) {
  const content = text.trim()
  if (!content || sending.value) {
    return
  }
  inputError.value = ''
  sending.value = true
  const question = store.add({ kind: 'question', content, createdAt: new Date().toISOString() })
  const pending = store.add({ kind: 'pending' })
  draft.value = ''
  scrollToEnd()
  try {
    const reply = await sendAssistantMessage(content)
    // 서버가 연락처를 가린 값으로 바꿔 보여 줌
    Object.assign(question, {
      content: reply.question.content,
      createdAt: reply.question.createdAt,
    })
    Object.assign(pending, {
      kind: 'answer',
      answer: reply.answer,
      createdAt: reply.answer.createdAt,
    })
    if (reply.answer.type === 'PROPOSAL') {
      proposals.refresh().catch(() => {})
    }
  } catch (error) {
    const response = error.response
    if (response?.status === 400 && Array.isArray(response.data?.data)) {
      // 입력 오류는 기록에서 빼고 입력창 아래에 보임
      store.remove(question, pending)
      draft.value = content
      inputError.value = response.data.data[0]?.message ?? response.data.message
    } else {
      const text =
        error.handled || !response
          ? '답을 받지 못했습니다. 다시 보내 주십시오.'
          : (response.data?.message ?? '답을 받지 못했습니다.')
      Object.assign(pending, { kind: 'error', text, retry: content, question })
    }
  } finally {
    sending.value = false
    scrollToEnd()
    input.value?.$el?.focus()
  }
}

function retry(entry) {
  store.remove(entry, entry.question)
  send(entry.retry)
}

async function runAction(action) {
  if (action.prompt) {
    send(action.prompt)
    return
  }
  draft.value = action.template
  await nextTick()
  const element = input.value?.$el
  if (element) {
    element.focus()
    element.setSelectionRange(...action.select)
  }
}

// Enter 보내기, Shift+Enter 줄바꿈. 한글 조합 중 Enter는 글자 확정이라 보내지 않음
function onKeydown(event) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    send()
  }
}

onMounted(() => {
  load()
  logBox.value?.addEventListener('scroll', onScroll, { passive: true })
})

onBeforeUnmount(() => logBox.value?.removeEventListener('scroll', onScroll))
</script>

<template>
  <div class="assistant">
    <PageHeader title="비서" :description="dayText" />

    <section ref="logBox" class="assistant-scroll" aria-live="polite">
      <div class="assistant-column">
        <Message v-if="loadFailed" severity="error" class="assistant-load-error">
          기록을 불러오지 못했습니다.
          <Button label="다시 불러오기" text size="small" @click="load" />
        </Message>

        <div v-if="isEmpty" class="welcome">
          <h2 class="welcome-title">무엇을 도와드릴까요?</h2>
          <p class="welcome-text">
            예약·객실·청소·판매 현황을 찾아 드리고, 바꾸는 요청은 제안으로 만들어 승인함에 올립니다.
          </p>
          <section v-for="group in actionGroups" :key="group.key" class="welcome-group">
            <header class="welcome-group-head">
              <strong>{{ group.title }}</strong>
              <span>{{ group.description }}</span>
            </header>
            <div class="welcome-grid">
              <button
                v-for="action in group.actions"
                :key="action.title"
                type="button"
                class="action-card"
                :disabled="sending"
                @click="runAction(action)"
              >
                <i :class="[action.icon, 'action-card-icon']" aria-hidden="true" />
                <span class="action-card-title">{{ action.title }}</span>
                <span class="action-card-text">{{ action.prompt ?? action.template }}</span>
              </button>
            </div>
          </section>
        </div>

        <template v-for="entry in entries" :key="entry.id">
          <div v-if="entry.kind === 'question'" class="turn is-user">
            <div class="user-bubble">{{ entry.content }}</div>
            <span class="turn-time tabular-nums"
              >{{ userName }} · {{ formatTime(entry.createdAt) }}</span
            >
          </div>

          <div v-else class="turn is-assistant">
            <span class="assistant-avatar" aria-hidden="true"><i class="pi pi-comments" /></span>
            <div class="assistant-body">
              <p v-if="entry.kind !== 'pending'" class="turn-meta tabular-nums">
                비서 · {{ entry.kind === 'error' ? '답하지 못함' : answerMeta(entry) }}
              </p>
              <div v-if="entry.kind === 'pending'" class="typing" aria-label="조회 중">
                <span /><span /><span />
                <em>조회 중…</em>
              </div>
              <AssistantAnswer v-else-if="entry.kind === 'answer'" :answer="entry.answer" />
              <p v-else-if="entry.kind === 'note'" class="note-text">{{ entry.text }}</p>
              <Message v-else-if="entry.kind === 'error'" severity="error" class="error-message">
                <div class="error-line">
                  <span>{{ entry.text }}</span>
                  <Button
                    label="다시 보내기"
                    icon="pi pi-refresh"
                    size="small"
                    text
                    :disabled="sending"
                    @click="retry(entry)"
                  />
                </div>
              </Message>
            </div>
          </div>
        </template>
      </div>
    </section>

    <div class="assistant-dock">
      <div class="assistant-column">
        <Button
          v-if="!atBottom"
          icon="pi pi-arrow-down"
          rounded
          severity="secondary"
          class="scroll-down"
          aria-label="맨 아래로"
          @click="scrollToEnd"
        />
        <div v-if="!isEmpty" class="chip-row">
          <button
            v-for="action in QUICK_ACTIONS"
            :key="action.title"
            type="button"
            class="chip"
            :disabled="sending"
            @click="runAction(action)"
          >
            <i :class="action.icon" aria-hidden="true" />
            {{ action.title }}
          </button>
        </div>

        <form
          :class="['composer', { 'is-invalid': inputError, 'is-busy': sending }]"
          @submit.prevent="send()"
        >
          <Textarea
            ref="input"
            v-model="draft"
            rows="1"
            auto-resize
            :maxlength="MAX_LENGTH"
            aria-label="질문"
            class="composer-input"
            @keydown="onKeydown"
          />
          <Button
            type="submit"
            icon="pi pi-arrow-up"
            rounded
            :disabled="!canSend"
            :loading="sending"
            aria-label="보내기"
            class="composer-send"
          />
        </form>
        <p v-if="inputError" class="composer-error">{{ inputError }}</p>
        <p class="composer-help">
          <span>이름·연락처 대신 예약번호로 물어보십시오.</span>
          <span class="tabular-nums">{{ draft.length }} / 2,000</span>
        </p>
      </div>
    </div>
  </div>
</template>

<style scoped>
.assistant {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 100px);
}

.assistant-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  border-top: 1px solid var(--p-pms-line-section);
}

.assistant-column {
  position: relative;
  width: 100%;
  max-width: 860px;
  margin: 0 auto;
  padding: 0 8px;
}

.assistant-load-error {
  margin-top: 16px;
}

/* 첫 화면 */
.welcome {
  padding: 48px 0 24px;
}

.welcome-title {
  margin: 0;
  font-size: 24px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.welcome-text {
  margin: 8px 0 28px;
  color: var(--p-pms-muted);
}

.welcome-group + .welcome-group {
  margin-top: 24px;
}

.welcome-group-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 10px;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.welcome-group-head strong {
  font-size: 15px;
  color: var(--p-pms-strong);
}

.welcome-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 10px;
}

.action-card {
  display: grid;
  grid-template-columns: 20px 1fr;
  align-content: start;
  gap: 4px 10px;
  padding: 14px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 8px;
  background: var(--p-content-background);
  font: inherit;
  text-align: left;
  cursor: pointer;
  transition:
    border-color 0.15s,
    background 0.15s;
}

.action-card:hover:not(:disabled) {
  border-color: var(--p-primary-color);
  background: var(--p-pms-subtle);
}

.action-card:disabled {
  cursor: default;
  opacity: 0.6;
}

.action-card-icon {
  grid-row: span 2;
  margin-top: 2px;
  color: var(--p-primary-color);
}

.action-card-title {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.action-card-text {
  font-size: 13px;
  line-height: 1.5;
  color: var(--p-pms-muted);
}

/* 대화 */
.turn {
  display: flex;
  margin: 20px 0;
}

.turn.is-user {
  flex-direction: column;
  align-items: flex-end;
}

.user-bubble {
  max-width: 72%;
  padding: 10px 14px;
  border-radius: 16px 16px 4px 16px;
  background: var(--p-pms-subtle);
  border: 1px solid var(--p-pms-line-row);
  color: var(--p-pms-strong);
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}

.turn-time {
  margin-top: 4px;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.turn.is-assistant {
  gap: 12px;
  align-items: flex-start;
}

.assistant-avatar {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: var(--p-primary-color);
  color: var(--p-primary-contrast-color);
  font-size: 14px;
}

.assistant-body {
  flex: 1;
  min-width: 0;
  padding-top: 4px;
}

.turn-meta {
  margin: 0 0 6px;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.note-text {
  margin: 0;
  font-size: 15px;
  line-height: 1.7;
  color: var(--p-pms-text);
}

.typing {
  display: flex;
  align-items: center;
  gap: 4px;
  height: 30px;
}

.typing span {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--p-pms-muted);
  animation: typing 1.2s infinite ease-in-out;
}

.typing span:nth-child(2) {
  animation-delay: 0.15s;
}

.typing span:nth-child(3) {
  animation-delay: 0.3s;
}

.typing em {
  margin-left: 8px;
  font-size: 13px;
  font-style: normal;
  color: var(--p-pms-muted);
}

@keyframes typing {
  0%,
  80%,
  100% {
    opacity: 0.3;
    transform: translateY(0);
  }
  40% {
    opacity: 1;
    transform: translateY(-3px);
  }
}

.error-message {
  max-width: 620px;
}

.error-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

/* 입력 */
.assistant-dock {
  padding-top: 12px;
}

.scroll-down {
  position: absolute;
  top: -56px;
  left: 50%;
  transform: translateX(-50%);
}

.chip-row {
  display: flex;
  gap: 6px;
  margin-bottom: 10px;
  padding-right: 32px;
  overflow-x: auto;
  scrollbar-width: none;
  /* 오른쪽이 더 있음을 흐리게 보임 */
  mask-image: linear-gradient(to right, black calc(100% - 48px), transparent);
}

.chip {
  display: inline-flex;
  flex: none;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 999px;
  background: var(--p-content-background);
  font: inherit;
  font-size: 13px;
  color: var(--p-pms-text);
  cursor: pointer;
}

.chip i {
  font-size: 12px;
  color: var(--p-primary-color);
}

.chip:hover:not(:disabled) {
  border-color: var(--p-primary-color);
}

.chip:disabled {
  cursor: default;
  opacity: 0.6;
}

.composer {
  display: flex;
  align-items: flex-end;
  gap: 8px;
  padding: 8px 8px 8px 14px;
  border: 1px solid var(--p-pms-line-head);
  border-radius: 14px;
  background: var(--p-content-background);
  transition: border-color 0.15s;
}

.composer:focus-within {
  border-color: var(--p-primary-color);
}

.composer.is-invalid {
  border-color: var(--p-pms-danger);
}

.composer-input {
  flex: 1;
  min-height: 36px;
  max-height: 200px;
  padding: 7px 0;
  border: 0;
  background: transparent;
  box-shadow: none;
  font-size: 15px;
  line-height: 1.5;
  resize: none;
}

.composer-input:focus {
  outline: none;
  box-shadow: none;
}

.composer-send {
  flex: none;
}

.composer-error {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--p-pms-danger);
}

.composer-help {
  display: flex;
  justify-content: space-between;
  margin: 6px 4px 0;
  font-size: 12px;
  color: var(--p-pms-muted);
}
</style>
