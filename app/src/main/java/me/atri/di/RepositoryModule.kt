package me.atri.di

import me.atri.data.UserDataManager
import me.atri.data.repository.ChatRepository
import me.atri.data.repository.DiaryRepository
import me.atri.data.repository.MemoRepository
import me.atri.data.repository.TodoRepository
import org.koin.dsl.module

val repositoryModule = module {
    single { ChatRepository(get(), get(), get(), get(), get()) }
    single { DiaryRepository(get(), get(), get(), get()) }
    single { TodoRepository(get()) }
    single { MemoRepository(get()) }
    single { UserDataManager(get()) }
}
