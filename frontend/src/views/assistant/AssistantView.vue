<!-- AI-02 비서: 전체 폭 기록(로그). 다시 열면 문장 기록만 보임(AP-09) -->
<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import Button from 'primevue/button'
import Message from 'primevue/message'
import Textarea from 'primevue/textarea'
import EmptyState from '@/common/components/EmptyState.vue'
import PageHeader from '@/common/components/PageHeader.vue'
import { formatMonthDay, formatTime } from '@/common/format'
import { fetchAssistantMessages, sendAssistantMessage } from '@/api/assistant'
import AssistantAnswer from './AssistantAnswer.vue'

const MAX_LENGTH = 2000

const businessDate = ref(null)
const userName = ref('')
const entries = ref([])
const loading = ref(true)
const loadFailed = ref(false)
const draft = ref('')
const sending = ref(false)
const inputError = ref('')
const logBox = ref(null)
let entryNo = 0

const canSend = computed(() => draft.value.trim().length > 0 && !sending.value)
const description = computed(() =>
  businessDate.value ? `영업일 ${formatMonthDay(businessDate.value)} 기준` : '',
)

function add(entry) {
  entries.value.push({ id: ++entryNo, ...entry })
  return entries.value[entries.value.length - 1]
}

async function scrollToEnd() {
  await nextTick()
  if (logBox.value) {
    logBox.value.scrollTop = logBox.value.scrollHeight
  }
}

async function load() {
  loading.value = true
  loadFailed.value = false
  try {
    const history = await fetchAssistantMessages()
    businessDate.value = history.businessDate
    userName.value = history.userName
    entries.value = []
    for (const message of history.messages) {
      if (message.type === 'USER') {
        add({
          kind: 'question',
          content: message.content,
          userName: history.userName,
          createdAt: message.createdAt,
        })
      } else {
        add({ kind: 'note', text: message.content, createdAt: message.createdAt })
      }
    }
  } catch {
    loadFailed.value = true
  } finally {
    loading.value = false
    scrollToEnd()
  }
}

async function send() {
  if (!canSend.value) {
    return
  }
  const content = draft.value.trim()
  inputError.value = ''
  sending.value = true
  const question = add({
    kind: 'question',
    content,
    userName: userName.value,
    createdAt: new Date().toISOString(),
  })
  const pending = add({ kind: 'pending' })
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
  } catch (error) {
    const response = error.response
    if (response?.status === 400 && Array.isArray(response.data?.data)) {
      // 입력 오류는 기록에서 빼고 입력창 아래에 보임
      entries.value = entries.value.filter((entry) => entry !== question && entry !== pending)
      draft.value = content
      inputError.value = response.data.data[0]?.message ?? response.data.message
    } else if (error.handled || !response) {
      Object.assign(pending, { kind: 'error', text: '답을 받지 못했습니다. 다시 물어 주십시오.' })
    } else {
      Object.assign(pending, {
        kind: 'error',
        text: response.data?.message ?? '답을 받지 못했습니다.',
      })
    }
  } finally {
    sending.value = false
    scrollToEnd()
  }
}

// Enter 보내기, Shift+Enter 줄바꿈. 한글 조합 중 Enter는 글자 확정이라 보내지 않음
function onKeydown(event) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    send()
  }
}

onMounted(load)
</script>

<template>
  <div class="assistant">
    <PageHeader title="비서" :description="description" />

    <section ref="logBox" class="assistant-log" aria-live="polite">
      <Message v-if="loadFailed" severity="error" size="small">
        기록을 불러오지 못했습니다.
        <Button label="다시 불러오기" text size="small" @click="load" />
      </Message>
      <EmptyState
        v-else-if="!loading && entries.length === 0"
        text="오늘 영업일 기준 운영 현황을 물어보십시오. 바꾸는 요청은 제안으로 등록해 승인함으로 보냅니다."
      />

      <article v-for="entry in entries" :key="entry.id" :class="['log-entry', `is-${entry.kind}`]">
        <template v-if="entry.kind === 'question'">
          <p class="log-meta">
            {{ entry.userName }} <span class="tabular-nums">{{ formatTime(entry.createdAt) }}</span>
          </p>
          <p class="log-question">{{ entry.content }}</p>
        </template>
        <p v-else-if="entry.kind === 'pending'" class="log-pending">조회 중…</p>
        <AssistantAnswer v-else-if="entry.kind === 'answer'" :answer="entry.answer" />
        <p v-else-if="entry.kind === 'note'" class="log-note">{{ entry.text }}</p>
        <p v-else-if="entry.kind === 'error'" class="log-error">{{ entry.text }}</p>
      </article>
    </section>

    <form class="assistant-input" @submit.prevent="send">
      <div class="assistant-input-row">
        <Textarea
          v-model="draft"
          rows="2"
          auto-resize
          :maxlength="MAX_LENGTH"
          :invalid="!!inputError"
          aria-label="질문"
          class="assistant-textarea"
          @keydown="onKeydown"
        />
        <Button type="submit" label="보내기" :disabled="!canSend" :loading="sending" />
      </div>
      <p v-if="inputError" class="assistant-input-error">{{ inputError }}</p>
      <p class="assistant-input-help">
        이름·연락처 대신 예약번호로 물어보십시오.
        <span class="tabular-nums">{{ draft.length }} / 2,000</span>
      </p>
    </form>
  </div>
</template>

<style scoped>
.assistant {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 100px);
}

.assistant-log {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  border-top: 1px solid var(--p-pms-line-section);
}

.log-entry {
  padding: 14px 4px;
  border-bottom: 1px solid var(--p-pms-line-row);
}

.log-entry.is-question {
  background: var(--p-pms-subtle);
}

.log-meta {
  margin: 0 0 4px;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.log-question {
  margin: 0;
  white-space: pre-wrap;
  color: var(--p-pms-strong);
}

.log-pending,
.log-note {
  margin: 0;
  color: var(--p-pms-muted);
}

.log-note {
  color: var(--p-pms-text);
}

.log-error {
  margin: 0;
  color: var(--p-pms-danger);
}

.assistant-input {
  padding-top: 12px;
  border-top: 1px solid var(--p-pms-line-section);
}

.assistant-input-row {
  display: flex;
  align-items: flex-end;
  gap: 8px;
}

.assistant-textarea {
  flex: 1;
  max-height: 160px;
}

.assistant-input-error {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--p-pms-danger);
}

.assistant-input-help {
  display: flex;
  justify-content: space-between;
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--p-pms-muted);
}
</style>
