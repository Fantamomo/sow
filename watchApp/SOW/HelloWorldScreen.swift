import SwiftUI
import Shared

/// Sample screen: shows the greeting from the shared Kotlin module.
struct HelloWorldScreen: View {
    var body: some View {
        VStack(spacing: 8) {
            Image(systemName: "bubble.left.and.bubble.right.fill")
                .font(.title2)
                .foregroundStyle(.tint)
            Text(Greeting.shared.hello())
                .font(.headline)
        }
        .navigationTitle("SOW")
    }
}

#Preview {
    HelloWorldScreen()
}
