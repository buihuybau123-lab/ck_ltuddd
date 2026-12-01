package com.tdtu.bankingapp.di

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.tdtu.bankingapp.data.repository.AccountRepositoryImpl
import com.tdtu.bankingapp.data.repository.AuthRepositoryImpl
import com.tdtu.bankingapp.domain.repository.AccountRepository
import com.tdtu.bankingapp.domain.repository.AuthRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton
    fun provideFirebaseAuth(): FirebaseAuth = FirebaseAuth.getInstance()

    @Provides @Singleton
    fun provideFirestore(): FirebaseFirestore = FirebaseFirestore.getInstance()

    @Provides @Singleton
    fun provideFirebaseStorage(): FirebaseStorage = FirebaseStorage.getInstance()

    @Provides @Singleton
    fun provideAuthRepository(
        auth: FirebaseAuth,
        firestore: FirebaseFirestore,
        storage: FirebaseStorage
    ): AuthRepository = AuthRepositoryImpl(auth, firestore, storage)

    @Provides @Singleton
    fun provideAccountRepository(
        firestore: FirebaseFirestore
    ): AccountRepository = AccountRepositoryImpl(firestore)
}
